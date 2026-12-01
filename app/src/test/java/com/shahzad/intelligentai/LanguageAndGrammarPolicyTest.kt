package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageAndGrammarPolicyTest {
    @Test
    fun detectsOwnerSpellingMistakeAndProvidesNothingOption() {
        val suggestion = InputSpellingGrammarChecker.check("who is your ower")
        assertNotNull(suggestion)
        assertEquals(4, suggestion!!.options.size)
        assertTrue(suggestion.options[0].contains("owner", ignoreCase = true))
        assertEquals("Nothing", suggestion.options[3])
    }

    @Test
    fun correctsCommonTypo() {
        val suggestion = InputSpellingGrammarChecker.check("teh teacher is here")
        assertNotNull(suggestion)
        assertTrue(suggestion!!.options[0].contains("the teacher", ignoreCase = true))
    }

    @Test
    fun detectsBasicSubjectVerbAgreementError() {
        val suggestion = InputSpellingGrammarChecker.check("he go to school")
        assertNotNull(suggestion)
        assertTrue(suggestion!!.options.any { it.contains("he goes to school", ignoreCase = true) })
    }

    @Test
    fun leavesUnrecognizedTextAlone() {
        assertEquals(null, InputSpellingGrammarChecker.check("What is photosynthesis?"))
    }
}
