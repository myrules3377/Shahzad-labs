package com.shahzad.intelligentai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechRecognizerPolicyTest {
    @Test
    fun prefersOnDeviceRecognitionOnAndroid33WhenAvailable() {
        assertTrue(SpeechRecognizerPolicy.shouldUseOnDevice(33, true))
        assertTrue(SpeechRecognizerPolicy.shouldUseOnDevice(35, true))
    }

    @Test
    fun usesSystemRecognizerWhenOnDeviceRecognitionIsUnavailable() {
        assertFalse(SpeechRecognizerPolicy.shouldUseOnDevice(33, false))
        assertFalse(SpeechRecognizerPolicy.shouldUseOnDevice(32, true))
        assertFalse(SpeechRecognizerPolicy.shouldUseOnDevice(32, false))
    }
}
