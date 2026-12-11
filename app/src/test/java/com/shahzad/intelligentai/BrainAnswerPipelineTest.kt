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


    @Test
    fun retrievedWebsiteEvidenceIsSummarizedAndCited() {
        val sources = listOf(
            ResearchSource(
                "Government overview",
                "https://example.org/government",
                "A government is the system or group of people governing an organized community, generally a state. It creates and enforces laws and provides public services.",
                "public-web"
            ),
            ResearchSource(
                "Public administration",
                "https://example.net/public-administration",
                "Government institutions administer public policy, manage public resources, and deliver services to the population.",
                "public-web"
            )
        )
        val answer = BrainAnswerPipeline.answerFromSources("What is government?", sources, "English")
        assertTrue(answer.contains("Research summary for:"))
        assertTrue(answer.contains("successfully retrieved, relevant public website sources"))
        assertTrue(answer.contains("[W1]"))
        assertTrue(answer.contains("[W2]"))
        assertTrue(answer.contains("Sources checked:"))
    }
}
