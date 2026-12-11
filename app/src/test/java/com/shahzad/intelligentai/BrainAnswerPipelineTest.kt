package com.shahzad.intelligentai

import org.junit.Assert.assertTrue
import org.junit.Test

class BrainAnswerPipelineTest {
    @Test
    fun governmentQuestionNeverUsesBuiltInFallbackWhenWebRetrievalFails() {
        val answer = BrainAnswerPipeline.answerOffline("what is government", "English")
        assertTrue(answer.contains("could not retrieve a relevant live website source", ignoreCase = true))
        assertTrue(!answer.contains("A government is the system", ignoreCase = true))
    }

    @Test
    fun romanUrduGovernmentQuestionNeverUsesBuiltInFallbackWhenWebRetrievalFails() {
        val answer = BrainAnswerPipeline.answerOffline("hukumat kya hai")
        assertTrue(answer.contains("Live website se relevant maloomat retrieve nahi hui", ignoreCase = true))
        assertTrue(!answer.contains("qawaneen", ignoreCase = true))
    }
    @Test
    fun internetSourcePipelineDoesNotSubstituteBuiltInGovernmentKnowledgeWhenNoSourcesMatch() {
        val answer = BrainAnswerPipeline.answerFromSources("what is government", emptyList(), "English")
        assertTrue(answer.contains("could not retrieve a relevant live website source", ignoreCase = true))
        assertTrue(!answer.contains("A government is the system", ignoreCase = true))
    }

    @Test
    fun internetSourcePipelineDoesNotSubstituteBuiltInKnowledgeForPakistanMeans() {
        val answer = BrainAnswerPipeline.answerFromSources("Pakistan means", emptyList(), "English")
        assertTrue(answer.contains("could not retrieve a relevant live website source", ignoreCase = true))
        assertTrue(!answer.contains("Land of the Pure", ignoreCase = true))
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
    fun searchResultSnippetsAreNotAcceptedAsVerifiedEvidence() {
        val answer = BrainAnswerPipeline.answerFromSources(
            "Pakistan",
            listOf(
                ResearchSource(
                    "Pakistan",
                    "https://wikipedia.org/wiki/Pakistan",
                    "Pakistan is in South Asia.",
                    "public-web-search-snippet"
                )
            ),
            "English"
        )
        assertTrue(answer.contains("could not retrieve a relevant live website source", ignoreCase = true))
        assertTrue(!answer.contains("Pakistan is in South Asia."))
    }

    @Test
    fun unselectedWebsiteDomainsAreIgnoredAsEvidence() {
        val answer = BrainAnswerPipeline.answerFromSources(
            "What is government?",
            listOf(
                ResearchSource(
                    "Government overview",
                    "https://example.org/government",
                    "A government is the system or group of people governing an organized community.",
                    "public-web-verified"
                )
            ),
            "English"
        )
        assertTrue(answer.contains("could not retrieve a relevant live website source", ignoreCase = true))
        assertTrue(!answer.contains("A government is the system", ignoreCase = true))
    }

    @Test
    fun multiplePagesFromOneHostAreNotTreatedAsIndependentSources() {
        val answer = BrainAnswerPipeline.answerFromSources(
            "What is government?",
            listOf(
                ResearchSource(
                    "Government overview",
                    "https://reuters.com/world/government",
                    "A government is the system or group of people governing an organized community.",
                    "public-web-verified"
                ),
                ResearchSource(
                    "Government institutions",
                    "https://www.reuters.com/world/institutions",
                    "Government institutions administer public policy and manage public resources.",
                    "public-web-verified"
                )
            ),
            "English"
        )
        assertTrue(answer.contains("[W1]"))
        assertTrue(!answer.contains("[W2]"))
        assertTrue(!answer.contains("Evidence cross-check:"))
    }

    @Test
    fun retrievedWebsiteEvidenceIsSummarizedAndCited() {
        val sources = listOf(
            ResearchSource(
                "Government overview",
                "https://reuters.com/world/",
                "A government is the system or group of people governing an organized community, generally a state. It creates and enforces laws and provides public services.",
                "public-web-verified"
            ),
            ResearchSource(
                "Public administration",
                "https://bbc.com/news",
                "Government institutions administer public policy, manage public resources, and deliver services to the population.",
                "public-web-verified"
            )
        )
        val answer = BrainAnswerPipeline.answerFromSources("What is government?", sources, "English")
        assertTrue(answer.contains("According to the selected websites:"))
        assertTrue(!answer.contains("Evidence items:"))
        assertTrue(!answer.contains("search-provider summaries:"))
        assertTrue(answer.contains("[W1]"))
        assertTrue(answer.contains("[W2]"))
        assertTrue(answer.contains("Sources used:"))
        assertTrue(answer.contains("Evidence cross-check:"))
        assertTrue(answer.contains("automated text-overlap signal"))
    }
}
