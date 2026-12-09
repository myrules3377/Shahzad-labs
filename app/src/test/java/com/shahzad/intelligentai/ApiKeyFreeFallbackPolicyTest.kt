package com.shahzad.intelligentai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiKeyFreeFallbackPolicyTest {
    @Test fun missingKeyUsesAlgorithms() {
        assertTrue(ApiKeyFreeFallbackPolicy.shouldUseAlgorithms(null))
        assertTrue(ApiKeyFreeFallbackPolicy.shouldUseAlgorithms(""))
        assertTrue(ApiKeyFreeFallbackPolicy.shouldUseAlgorithms("   "))
    }

    @Test fun configuredKeyKeepsOnlineAiPath() {
        assertFalse(ApiKeyFreeFallbackPolicy.shouldUseAlgorithms("configured-key"))
    }

    @Test fun managedGatewayCanBeTriedWithoutLocalKey() {
        assertFalse(ApiKeyFreeFallbackPolicy.shouldUseAlgorithms(null, managedGatewayAvailable = true))
    }
}
