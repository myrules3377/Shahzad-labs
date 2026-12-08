package com.shahzad.intelligentai

import android.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MessageCryptoFingerprintTest {
    @Test
    fun fingerprintIsStableForSamePublicKey() {
        val key = Base64.encodeToString(byteArrayOf(1, 2, 3, 4, 5, 6), Base64.NO_WRAP)
        assertEquals(MessageCrypto.fingerprint(key), MessageCrypto.fingerprint(key))
    }

    @Test
    fun fingerprintChangesWhenPublicKeyChanges() {
        val first = Base64.encodeToString(byteArrayOf(1, 2, 3, 4), Base64.NO_WRAP)
        val second = Base64.encodeToString(byteArrayOf(4, 3, 2, 1), Base64.NO_WRAP)
        assertNotEquals(MessageCrypto.fingerprint(first), MessageCrypto.fingerprint(second))
    }
}
