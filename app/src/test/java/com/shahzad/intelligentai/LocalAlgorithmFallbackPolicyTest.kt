package com.shahzad.intelligentai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAlgorithmFallbackPolicyTest {
    @Test
    fun disabledManagedAiUsesLocalFallbackWhenNoUserKeyExists() {
        val failure = HubApiException(
            403,
            "AI tools are currently disabled by the administrator.",
            localFallbackAllowed = false
        )
        assertTrue(LocalAlgorithmFallbackPolicy.shouldUseLocalFallback(failure, hasUserApiKey = false))
    }

    @Test
    fun individuallyDisabledAdminToolCannotBeBypassedByLocalFallback() {
        val failure = HubApiException(
            403,
            "This Agent AI tool is disabled by Admin. Enable it, Save, then Deploy to Users.",
            localFallbackAllowed = false
        )
        assertFalse(LocalAlgorithmFallbackPolicy.shouldUseLocalFallback(failure, hasUserApiKey = false))
    }

    @Test
    fun configuredKeyDoesNotSilentlyBypassAdminPolicy() {
        val failure = HubApiException(403, "Agent AI Tools Master is OFF.", localFallbackAllowed = false)
        assertFalse(LocalAlgorithmFallbackPolicy.shouldUseLocalFallback(failure, hasUserApiKey = true))
    }

    @Test
    fun quotaAndAuthenticationFailuresNeverUseLocalFallback() {
        assertFalse(LocalAlgorithmFallbackPolicy.shouldUseLocalFallback(
            HubApiException(403, "Quota reached.", quotaEnforced = true, localFallbackAllowed = false),
            hasUserApiKey = false
        ))
        assertFalse(LocalAlgorithmFallbackPolicy.shouldUseLocalFallback(
            HubApiException(401, "Session expired.", localFallbackAllowed = false),
            hasUserApiKey = false
        ))
    }
}
