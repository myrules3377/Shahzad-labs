package com.shahzad.intelligentai

import org.junit.Assert.assertTrue
import org.junit.Test

class BrainAnswerPipelineTest {
    @Test
    fun governmentQuestionHasUsefulOfflineFallbackWhenWebRetrievalFails() {
        val answer = BrainAnswerPipeline.answerOffline("what is government", "English")
        assertTrue(answer.contains("Government", ignoreCase = true))
        assertTrue(answer.contains("laws", ignoreCase = true) || answer.contains("public services", ignoreCase = true))
    }

    @Test
    fun romanUrduGovernmentQuestionHasUsefulOfflineFallback() {
        val answer = BrainAnswerPipeline.answerOffline("hukumat kya hai")
        assertTrue(answer.contains("Government", ignoreCase = true))
        assertTrue(answer.contains("qawaneen", ignoreCase = true))
    }
    @Test
    fun internetSourcePipelineDoesNotSubstituteOfflineGovernmentKnowledge() {
        val answer = BrainAnswerPipeline.answerFromSources("what is government", emptyList(), "English")
        assertTrue(answer.contains("live website source", ignoreCase = true))
        assertTrue(!answer.contains("Government ya hukumat woh idaraati", ignoreCase = true))
    }

}
