package com.shahzad.intelligentai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import java.security.SecureRandom

internal enum class PinUnlockResult { MAIN, DECOY, INVALID }

/**
 * Local encrypted storage. AES key is generated and held by Android Keystore.
 * Never log plaintext API keys or PIN values.
 */
class SecureVault(context: android.content.Context) {
    private val prefs = context.getSharedPreferences("secure_vault", android.content.Context.MODE_PRIVATE)
    private val alias = "shahzad_vault_aes"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(
            alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }

    fun put(name: String, value: String) {
        if (value.isBlank()) { prefs.edit().remove(name).apply(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + encrypted
        prefs.edit().putString(name, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    /** Persist security-sensitive cursors/dedupe state before triggering external side effects. */
    fun putSync(name: String, value: String): Boolean {
        val editor = prefs.edit()
        if (value.isBlank()) editor.remove(name)
        else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val packed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            editor.putString(name, Base64.encodeToString(packed, Base64.NO_WRAP))
        }
        return editor.commit()
    }

    fun putEncryptedBatchSync(values: Map<String, String>): Boolean {
        return try {
            val editor = prefs.edit()
            values.forEach { (name, value) ->
                if (value.isBlank()) editor.remove(name)
                else {
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.ENCRYPT_MODE, key())
                    val packed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
                    editor.putString(name, Base64.encodeToString(packed, Base64.NO_WRAP))
                }
            }
            editor.commit()
        } catch (_: Exception) { false }
    }

    fun get(name: String): String? {
        return try {
            val packed = prefs.getString(name, null) ?: return null
            val bytes = Base64.decode(packed, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val ciphertext = bytes.copyOfRange(12, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) { null }
    }

    fun has(name: String): Boolean = !get(name).isNullOrBlank()

    /** Distinguishes an absent Vault entry from a stored value that cannot be decrypted. */
    fun entryStatus(name: String): String {
        if (!prefs.contains(name)) return "Not Set"
        return if (get(name).isNullOrBlank()) "Error • saved entry cannot be decrypted" else "Active • saved locally (provider not verified)"
    }

    fun remove(name: String) { prefs.edit().remove(name).apply() }

    fun setPin(pin: CharArray) {
        try {
            require(pin.size in 4..8) { "PIN 4–8 digits ka hona chahiye." }
            require(!matchesStoredPin(pin, "decoy_pin_salt", "decoy_pin_hash")) {
                "Main PIN aur Decoy PIN alag hone chahiye."
            }
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val hash = derive(pin, salt)
            prefs.edit()
                .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
                .putBoolean("pin_enabled", true).apply()
        } finally { pin.fill('\u0000') }
    }

    fun setDecoyPin(pin: CharArray) {
        try {
            require(hasPin()) { "Pehle main PIN configure karein." }
            require(pin.size in 4..8) { "Decoy PIN 4–8 digits ka hona chahiye." }
            require(!matchesStoredPin(pin, "pin_salt", "pin_hash")) {
                "Decoy PIN main PIN se different hona chahiye."
            }
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val hash = derive(pin, salt)
            prefs.edit()
                .putString("decoy_pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("decoy_pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
                .putBoolean("decoy_pin_configured", true).apply()
        } finally { pin.fill('\u0000') }
    }

    fun clearDecoyPin() {
        prefs.edit().remove("decoy_pin_salt").remove("decoy_pin_hash")
            .putBoolean("decoy_pin_configured", false).apply()
    }

    fun hasPin(): Boolean = prefs.getBoolean("pin_enabled", false)
    fun hasDecoyPin(): Boolean = prefs.getBoolean("decoy_pin_configured", false) &&
        prefs.contains("decoy_pin_salt") && prefs.contains("decoy_pin_hash")
    fun pinEnabled(): Boolean = prefs.getBoolean("lock_enabled", false)
    fun setLockEnabled(enabled: Boolean) { prefs.edit().putBoolean("lock_enabled", enabled).apply() }

    internal fun verifyPinMode(pin: CharArray): PinUnlockResult {
        return try {
            val mainMatch = matchesStoredPin(pin, "pin_salt", "pin_hash")
            val decoyMatch = hasDecoyPin() && matchesStoredPin(pin, "decoy_pin_salt", "decoy_pin_hash")
            when {
                mainMatch -> PinUnlockResult.MAIN
                decoyMatch -> PinUnlockResult.DECOY
                else -> PinUnlockResult.INVALID
            }
        } finally { pin.fill('\u0000') }
    }

    fun verifyPin(pin: CharArray): Boolean = verifyPinMode(pin) == PinUnlockResult.MAIN

    private fun matchesStoredPin(pin: CharArray, saltKey: String, hashKey: String): Boolean {
        return try {
            val saltText = prefs.getString(saltKey, null) ?: return false
            val hashText = prefs.getString(hashKey, null) ?: return false
            val salt = Base64.decode(saltText, Base64.NO_WRAP)
            val expected = Base64.decode(hashText, Base64.NO_WRAP)
            derive(pin, salt).contentEquals(expected)
        } catch (_: Exception) { false }
    }

    private fun derive(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, 150_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
}

internal const val PREVIEW_BACKEND_URL = "https://shahzad-labs-phase2-preview.myrules3377.workers.dev"
internal const val PRODUCTION_BACKEND_URL = "https://restless-star-1b06.myrules3377.workers.dev"

/** This build is pinned to the isolated Preview Worker; never forward session tokens to a saved custom host. */
fun SecureVault.backendBaseUrl(): String = PREVIEW_BACKEND_URL
