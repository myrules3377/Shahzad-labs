package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class IdeaGenerationEngineTest {
    @Test
    fun generatesFiveStudyIdeasWithoutApiKey() {
        val ideas = IdeaGenerationEngine.generate("Chemistry revision", "Study & Learning")
        assertEquals(5, ideas.size)
        assertFalse(ideas.first().solution.isBlank())
        assertFalse(ideas.first().firstStep.isBlank())
    }

    @Test
    fun rejectsBlankTopic() {
        assertThrows(IllegalArgumentException::class.java) {
            IdeaGenerationEngine.generate("  ", "Apps & Technology")
        }
    }
}
