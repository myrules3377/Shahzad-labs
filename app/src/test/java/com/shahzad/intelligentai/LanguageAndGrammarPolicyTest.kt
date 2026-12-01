package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageAndGrammarPolicyTest {
    @Test
    fun ownerSpellingSuggestionHasFourOptionsAndOneCorrectAnswer() {
        val suggestion = InputSpellingGrammarChecker.check("who is your ower")
        assertNotNull(suggestion)
        assertEquals(4, suggestion!!.options.size)
        assertTrue(suggestion.options[suggestion.correctOptionIndex].contains("owner", ignoreCase = true))
        assertTrue(suggestion.explanation.contains("owner", ignoreCase = true))
        assertTrue(suggestion.correctOptionIndex in 0..3)
    }

    @Test
    fun commonTypoHasCorrectOptionMarked() {
        val suggestion = InputSpellingGrammarChecker.check("teh teacher is here")
        assertNotNull(suggestion)
        assertTrue(suggestion!!.options[suggestion.correctOptionIndex].contains("the teacher", ignoreCase = true))
    }

    @Test
    fun subjectVerbAgreementHasFourChoicesAndExplanation() {
        val suggestion = InputSpellingGrammarChecker.check("he go to school")
        assertNotNull(suggestion)
        assertEquals(4, suggestion!!.options.size)
        assertTrue(suggestion.options[suggestion.correctOptionIndex].contains("he goes to school", ignoreCase = true))
        assertTrue(suggestion.explanation.contains("goes"))
    }

    @Test
    fun leavesUnrecognizedTextAlone() {
        assertEquals(null, InputSpellingGrammarChecker.check("What is photosynthesis?"))
    }
}
