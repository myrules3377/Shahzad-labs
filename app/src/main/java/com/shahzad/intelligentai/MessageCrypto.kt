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
        vault.get(PUBLIC_KEY + userId)?.let { existing ->
            if (vault.has(PRIVATE_KEY + userId)) return existing
        }
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(3072, SecureRandom())
        val pair = generator.generateKeyPair()
        val publicValue = Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP)
        val privateValue = Base64.encodeToString(pair.private.encoded, Base64.NO_WRAP)
        vault.put(PUBLIC_KEY + userId, publicValue)
        vault.put(PRIVATE_KEY + userId, privateValue)
        return publicValue
    }

    fun publicKey(vault: SecureVault, userId: String): String =
        vault.get(PUBLIC_KEY + userId) ?: ensureKeyPair(vault, userId)

    fun fingerprint(encodedPublicKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(Base64.decode(encodedPublicKey, Base64.DEFAULT))
        return digest.joinToString(":") { "%02X".format(it) }
    }

    fun encryptText(plainText: String, recipients: Map<String, String>): JSONObject =
        encryptBytes(plainText.toByteArray(Charsets.UTF_8), recipients).put("contentType", "text/plain; charset=utf-8")

    fun encryptBytes(bytes: ByteArray, recipients: Map<String, String>): JSONObject {
        require(recipients.isNotEmpty()) { "At least one recipient public key is required." }
        require(bytes.size <= 100 * 1024 * 1024) { "Encrypted item is larger than the 100 MB limit." }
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

    fun decryptBytes(vault: SecureVault, userId: String, envelope: JSONObject): ByteArray {
        val wrapped = envelope.optJSONObject("wrappedKeys")
            ?: throw IllegalArgumentException("Encrypted key envelope missing.")
        val wrappedKey = wrapped.optString(userId)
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
