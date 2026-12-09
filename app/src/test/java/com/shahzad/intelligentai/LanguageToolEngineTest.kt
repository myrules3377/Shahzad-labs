package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanguageToolEngineTest {
    @Test
    fun everyDetectedLanguageHasCanonicalSupportedValue() {
        val samples = mapOf(
            "always reply in Roman Urdu" to "Roman Urdu",
            "always reply in English" to "English",
            "always reply in Urdu" to "Urdu",
            "always reply in Hindi" to "Hindi",
            "always reply in Arabic" to "Arabic",
            "always reply in Spanish" to "Spanish",
            "always reply in French" to "French"
        )
        samples.forEach { (command, expected) ->
            val detected = LanguageToolEngine.detectCommand(command)
            assertEquals(expected, LanguageToolEngine.canonicalLanguage(detected.orEmpty()))
        }
    }

    @Test
    fun unsupportedLanguageIsNotSilentlyAccepted() {
        assertNull(LanguageToolEngine.canonicalLanguage("Klingon"))
    }
}
