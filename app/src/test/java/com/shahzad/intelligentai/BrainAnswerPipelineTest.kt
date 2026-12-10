package com.shahzad.intelligentai

import org.junit.Assert.assertTrue
import org.junit.Test

class BrainAnswerPipelineTest {
    @Test
    fun governmentQuestionDoesNotUseOfflineFallbackWhenWebRetrievalFails() {
        val answer = BrainAnswerPipeline.answerOffline("what is government", "English")
        assertTrue(answer.contains("could not retrieve a relevant live website source", ignoreCase = true))
        assertTrue(!answer.contains("Government ya hukumat woh idaraati", ignoreCase = true))
    }

    @Test
    fun romanUrduGovernmentQuestionDoesNotUseOfflineFallback() {
        val answer = BrainAnswerPipeline.answerOffline("hukumat kya hai")
        assertTrue(answer.contains("Live website se relevant maloomat retrieve nahi hui", ignoreCase = true))
        assertTrue(!answer.contains("qawaneen", ignoreCase = true))
    }
    @Test
    fun internetSourcePipelineDoesNotSubstituteOfflineGovernmentKnowledge() {
        val answer = BrainAnswerPipeline.answerFromSources("what is government", emptyList(), "English")
        assertTrue(answer.contains("live website source", ignoreCase = true))
        assertTrue(!answer.contains("Government ya hukumat woh idaraati", ignoreCase = true))
    }

}
