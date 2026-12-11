package com.shahzad.intelligentai

import org.junit.Assert.assertTrue
import org.junit.Test

class BrainAnswerPipelineTest {
    @Test
    fun governmentQuestionUsesClearlyLabelledBuiltInFallbackWhenWebRetrievalFails() {
        val answer = BrainAnswerPipeline.answerOffline("what is government", "English")
        assertTrue(answer.contains("A government is the system", ignoreCase = true))
        assertTrue(answer.contains("not been live-verified", ignoreCase = true))
    }

    @Test
    fun romanUrduGovernmentQuestionUsesBuiltInFallbackWhenWebRetrievalFails() {
        val answer = BrainAnswerPipeline.answerOffline("hukumat kya hai")
        assertTrue(answer.contains("qawaneen", ignoreCase = true))
        assertTrue(answer.contains("live web verification nahi hui", ignoreCase = true))
    }
    @Test
    fun internetSourcePipelineUsesBuiltInGovernmentKnowledgeWhenNoSourcesMatch() {
        val answer = BrainAnswerPipeline.answerFromSources("what is government", emptyList(), "English")
        assertTrue(answer.contains("A government is the system", ignoreCase = true))
        assertTrue(answer.contains("not been live-verified", ignoreCase = true))
    }

    @Test
    fun internetSourcePipelineAnswersPakistanMeansFromBuiltInKnowledge() {
        val answer = BrainAnswerPipeline.answerFromSources("Pakistan means", emptyList(), "English")
        assertTrue(answer.contains("Land of the Pure", ignoreCase = true))
        assertTrue(answer.contains("not been live-verified", ignoreCase = true))
    }

    @Test
    fun privatePromptsNeverUseBuiltInFallbackAfterPrivacyScreening() {
        val answer = BrainAnswerPipeline.answerFromSources(
            "My email is student@example.com, what is government?",
            emptyList(),
            "English"
        )
        assertTrue(answer.contains("For privacy", ignoreCase = true))
        assertTrue(!answer.contains("A government is the system", ignoreCase = true))
    }


    @Test
    fun shortRelevantSearchSummariesAreNotDiscarded() {
        val answer = BrainAnswerPipeline.answerFromSources(
            "Pakistan",
            listOf(
                ResearchSource(
                    "Pakistan",
                    "https://example.org/pakistan",
                    "Pakistan is in South Asia.",
                    "public-web-search-snippet"
                )
            ),
            "English"
        )
        assertTrue(answer.contains("Pakistan is in South Asia."))
        assertTrue(answer.contains("Evidence limitation"))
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
