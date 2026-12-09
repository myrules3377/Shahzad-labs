package com.shahzad.intelligentai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class SessionTokenExpiryTest {
    private fun token(exp: Long): String {
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"iss":"shahzad-premium","exp":$exp}""".toByteArray())
        return "header.$payload.signature"
    }

    @Test
    fun acceptsOnlyTokensWhoseExpiryIsInTheFuture() {
        assertTrue(isSessionTokenLocallyUnexpired(token(1_001L), nowSeconds = 1_000L))
        assertFalse(isSessionTokenLocallyUnexpired(token(1_000L), nowSeconds = 1_000L))
        assertFalse(isSessionTokenLocallyUnexpired(token(999L), nowSeconds = 1_000L))
    }

    @Test
    fun rejectsMalformedTokensAndMissingExpiry() {
        assertFalse(isSessionTokenLocallyUnexpired("not-a-jwt", nowSeconds = 1_000L))
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"iss":"shahzad-premium"}""".toByteArray())
        assertFalse(isSessionTokenLocallyUnexpired("header.$payload.signature", nowSeconds = 1_000L))
    }
}
