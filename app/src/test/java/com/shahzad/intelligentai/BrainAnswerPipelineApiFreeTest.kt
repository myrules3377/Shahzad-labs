package com.shahzad.intelligentai

import org.junit.Assert.assertTrue
import org.junit.Test

class BrainAnswerPipelineApiFreeTest {
    @Test
    fun adminDisabledResearchUsesBundledOfflineKnowledgeOnly() {
        val result = BrainAnswerPipeline.answerOffline("What is an algorithm?", "English")
        assertTrue(result.contains("ordered instructions"))
        assertTrue(result.contains("Algorithm"))
    }

    @Test
    fun answersCommonPoliceQuestionFromOfflineKnowledgeWithoutInventingCurrentDetails() {
        val result = BrainAnswerPipeline.answerOffline("What is police?", "English")

        assertTrue(result.contains("Police"))
        assertTrue(result.contains("law-enforcement"))
        assertTrue(result.contains("official rules"))
    }

    @Test
    fun unknownOfflineTopicIsNotPresentedAsVerifiedFact() {
        val result = BrainAnswerPipeline.answerOffline("What is quantum police law?", "English")

        assertTrue(result.contains("could not retrieve a relevant live website source"))
        assertTrue(result.contains("quantum police law"))
        assertTrue(!result.contains("\nPolice\n"))
    }

    @Test
    fun summarizesAlreadyRetrievedPublicSourcesWithoutProviderKey() {
        val result = BrainAnswerPipeline.answerFromSources(
            "What is a police officer?",
            listOf(
                ResearchSource(
                    title = "Police officer",
                    location = "https://example.org/police",
                    excerpt = "Police officers are public servants responsible for enforcing laws, preventing crime, responding to emergencies, and helping protect communities.",
                    sourceType = "public-web-direct"
                )
            ),
            "English"
        )

        assertTrue(result.contains("Police officer"))
        assertTrue(result.contains("enforcing laws"))
        assertTrue(result.contains("https://example.org/police"))
    }
}
