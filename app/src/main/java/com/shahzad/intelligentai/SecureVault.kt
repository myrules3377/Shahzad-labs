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
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt)
        prefs.edit()
            .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .putBoolean("pin_enabled", true).apply()
        pin.fill('\u0000')
    }

    fun hasPin(): Boolean = prefs.getBoolean("pin_enabled", false)
    fun pinEnabled(): Boolean = prefs.getBoolean("lock_enabled", false)
    fun setLockEnabled(enabled: Boolean) { prefs.edit().putBoolean("lock_enabled", enabled).apply() }

    fun verifyPin(pin: CharArray): Boolean {
        return try {
            val salt = Base64.decode(prefs.getString("pin_salt", "")!!, Base64.NO_WRAP)
            val expected = Base64.decode(prefs.getString("pin_hash", "")!!, Base64.NO_WRAP)
            val actual = derive(pin, salt)
            actual.contentEquals(expected)
        } catch (_: Exception) { false }
        finally { pin.fill('\u0000') }
    }

    private fun derive(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, 150_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
}
