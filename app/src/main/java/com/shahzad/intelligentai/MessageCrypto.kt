package com.shahzad.intelligentai

import android.util.Base64
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

/**
 * Client-side envelope encryption:
 * - AES-256-GCM encrypts message/file bytes.
 * - RSA-OAEP-SHA256 wraps the random AES key separately for each recipient.
 * The backend stores/relays the ciphertext envelope only.
 */
object MessageCrypto {
    private const val PUBLIC_KEY = "hub_rsa_public_"
    private const val PRIVATE_KEY = "hub_rsa_private_"
    private val oaep = OAEPParameterSpec(
        "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT
    )

    fun ensureKeyPair(vault: SecureVault, userId: String): String {
        val existingPublic = vault.get(PUBLIC_KEY + userId)
        val existingPrivate = vault.get(PRIVATE_KEY + userId)
        if (existingPublic != null && existingPrivate != null) return existingPublic
        require(existingPublic == null && existingPrivate == null) {
            "Local chat key pair is incomplete. It was preserved; restore the matching encrypted backup before creating a new key."
        }
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(3072, SecureRandom())
        val pair = generator.generateKeyPair()
        val publicValue = Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP)
        val privateValue = Base64.encodeToString(pair.private.encoded, Base64.NO_WRAP)
        if (existingPrivate == null) {
            if (existingPublic == null) vault.put(PUBLIC_KEY + userId, publicValue)
            vault.put(PRIVATE_KEY + userId, privateValue)
        }
        return publicValue
    }

    /** Admin keypair is generated locally; the private half remains in SecureVault. */
    fun ensureAdminKeyPair(vault: SecureVault): String = ensureKeyPair(vault, "admin")

    fun publicKey(vault: SecureVault, userId: String): String =
        vault.get(PUBLIC_KEY + userId) ?: ensureKeyPair(vault, userId)

    fun fingerprint(encodedPublicKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(Base64.decode(encodedPublicKey, Base64.DEFAULT))
        return digest.joinToString(":") { "%02X".format(it) }
    }

    fun encryptText(plainText: String, recipients: Map<String, String>): JSONObject =
        encryptBytes(plainText.toByteArray(Charsets.UTF_8), recipients).put("contentType", "text/plain; charset=utf-8")

    /**
     * Channel-safe envelope format: wrap the content key by public-key fingerprint,
     * so the sender does not need a list of channel member IDs.
     */
    fun encryptTextForPublicKeys(plainText: String, publicKeys: List<String>): JSONObject {
        val recipients = publicKeys.distinct().associateBy(
            keySelector = { fingerprint(it) },
            valueTransform = { it }
        )
        return encryptText(plainText, recipients).put("wrappedKeyMode", "PUBLIC_KEY_FINGERPRINT_V1")
    }

    fun encryptBytesForPublicKeys(bytes: ByteArray, publicKeys: List<String>): JSONObject {
        val recipients = publicKeys.distinct().associateBy(
            keySelector = { fingerprint(it) },
            valueTransform = { it }
        )
        return encryptBytes(bytes, recipients).put("wrappedKeyMode", "PUBLIC_KEY_FINGERPRINT_V1")
    }

    fun encryptBytes(bytes: ByteArray, recipients: Map<String, String>): JSONObject {
        require(recipients.isNotEmpty()) { "At least one recipient public key is required." }
        require(bytes.size <= 25 * 1024 * 1024) { "Attachments are limited to 25 MB in this app build." }
        val aes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aes, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(bytes)
        val wrapped = JSONObject()
        recipients.forEach { (recipientId, encodedKey) ->
            val key = KeyFactory.getInstance("RSA").generatePublic(
                X509EncodedKeySpec(Base64.decode(encodedKey, Base64.DEFAULT))
            )
            val wrap = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
            wrap.init(Cipher.ENCRYPT_MODE, key, oaep)
            wrapped.put(recipientId, Base64.encodeToString(wrap.doFinal(aes.encoded), Base64.NO_WRAP))
        }
        return JSONObject()
            .put("algorithm", "AES-256-GCM+RSA-OAEP-SHA256")
            .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .put("wrappedKeys", wrapped)
            .put("keyVersion", 1)
    }

    private fun deriveBackupKey(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = javax.crypto.spec.PBEKeySpec(password, salt, iterations, 256)
        return try {
            javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } finally { spec.clearPassword() }
    }

    /**
     * Encrypts the RSA private key using a key derived from the account password.
     * The server stores this JSON ciphertext only; the plaintext private key never leaves the device.
     */
    fun createPasswordEncryptedBackup(vault: SecureVault, userId: String, password: CharArray): JSONObject {
        val publicValue = publicKey(vault, userId)
        val privateValue = vault.get(PRIVATE_KEY + userId)
            ?: throw IllegalStateException("Private chat key is not available on this device.")
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val iterations = 310_000
        val keyBytes = deriveBackupKey(password, salt, iterations)
        password.fill('\u0000')
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(privateValue.toByteArray(Charsets.UTF_8))
        return JSONObject()
            .put("version", 1)
            .put("kdf", "PBKDF2WithHmacSHA256")
            .put("iterations", iterations)
            .put("publicKey", publicValue)
            .put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
    }

    /** Restores an encrypted account key backup on a new authorized device. */
    fun restorePasswordEncryptedBackup(vault: SecureVault, userId: String, password: CharArray, backup: JSONObject): String {
        require(backup.optInt("version") == 1 && backup.optString("kdf") == "PBKDF2WithHmacSHA256") {
            "Unsupported encrypted key-backup format."
        }
        val iterations = backup.optInt("iterations", 0)
        require(iterations in 100_000..1_000_000) { "Invalid key-backup KDF settings." }
        val salt = Base64.decode(backup.getString("salt"), Base64.DEFAULT)
        val iv = Base64.decode(backup.getString("iv"), Base64.DEFAULT)
        val ciphertext = Base64.decode(backup.getString("ciphertext"), Base64.DEFAULT)
        val keyBytes = deriveBackupKey(password, salt, iterations)
        password.fill('\u0000')
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        val privateValue = String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        val publicValue = backup.getString("publicKey")

        // Never replace an existing local private key during login or re-sync.
        val existingPublic = vault.get(PUBLIC_KEY + userId)
        val existingPrivate = vault.get(PRIVATE_KEY + userId)
        require(existingPrivate == null || (existingPublic == publicValue && existingPrivate == privateValue)) {
            "A different local private chat key already exists. It was not overwritten."
        }
        require(existingPublic == null || existingPublic == publicValue) {
            "Encrypted backup belongs to a different public key. Existing local keys were not changed."
        }

        // Verify that the recovered private key matches its public key before storing it.
        val privateKey = KeyFactory.getInstance("RSA").generatePrivate(
            PKCS8EncodedKeySpec(Base64.decode(privateValue, Base64.DEFAULT))
        )
        val publicKeyObject = KeyFactory.getInstance("RSA").generatePublic(
            X509EncodedKeySpec(Base64.decode(publicValue, Base64.DEFAULT))
        )
        val challenge = ByteArray(32).also(SecureRandom()::nextBytes)
        val signer = java.security.Signature.getInstance("SHA256withRSA")
        signer.initSign(privateKey)
        signer.update(challenge)
        val signature = signer.sign()
        val verifier = java.security.Signature.getInstance("SHA256withRSA")
        verifier.initVerify(publicKeyObject)
        verifier.update(challenge)
        require(verifier.verify(signature)) { "Recovered private key does not match the account public key." }

        vault.put(PUBLIC_KEY + userId, publicValue)
        vault.put(PRIVATE_KEY + userId, privateValue)
        return publicValue
    }

    fun decryptBytes(vault: SecureVault, userId: String, envelope: JSONObject): ByteArray {
        val wrapped = envelope.optJSONObject("wrappedKeys")
            ?: throw IllegalArgumentException("Encrypted key envelope missing.")
        val legacyWrappedKey = wrapped.optString(userId)
        val ownPublicKey = vault.get(PUBLIC_KEY + userId).orEmpty()
        val fingerprintWrappedKey = if (ownPublicKey.isNotBlank()) wrapped.optString(fingerprint(ownPublicKey)) else ""
        val wrappedKey = legacyWrappedKey.ifBlank { fingerprintWrappedKey }
        require(wrappedKey.isNotBlank()) { "This message was not encrypted for this account." }
        val privateEncoded = vault.get(PRIVATE_KEY + userId)
            ?: throw IllegalStateException("This device's private chat key is missing.")
        val privateKey = KeyFactory.getInstance("RSA").generatePrivate(
            PKCS8EncodedKeySpec(Base64.decode(privateEncoded, Base64.DEFAULT))
        )
        val unwrap = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        unwrap.init(Cipher.DECRYPT_MODE, privateKey, oaep)
        val aesBytes = unwrap.doFinal(Base64.decode(wrappedKey, Base64.DEFAULT))
        val iv = Base64.decode(envelope.getString("iv"), Base64.DEFAULT)
        val ciphertext = Base64.decode(envelope.getString("ciphertext"), Base64.DEFAULT)
        val decrypt = Cipher.getInstance("AES/GCM/NoPadding")
        decrypt.init(Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(aesBytes, "AES"), GCMParameterSpec(128, iv))
        return decrypt.doFinal(ciphertext)
    }

    fun decryptText(vault: SecureVault, userId: String, envelope: JSONObject): String =
        String(decryptBytes(vault, userId, envelope), Charsets.UTF_8)
}
