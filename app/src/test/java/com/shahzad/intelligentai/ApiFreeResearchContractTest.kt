package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiFreeResearchContractTest {
    @Test
    fun researchQueryPlannerCreatesBoundedDistinctAngles() {
        val plan = ResearchQueryPlanner.plan("What is renewable energy?")
        assertEquals("What is renewable energy", plan.originalQuestion)
        assertTrue(plan.queries.isNotEmpty())
        assertTrue(plan.queries.size <= 4)
        assertEquals(plan.queries.size, plan.queries.distinct().size)
        assertEquals(plan.originalQuestion, plan.queries.first())
    }

    @Test
    fun curatedDomainSelectionRotatesWithoutDuplicates() {
        val first = TrustedPublicSources.relevantDomains("programming", offset = 0, limit = 20)
        val rotated = TrustedPublicSources.relevantDomains("programming", offset = 5, limit = 10)
        assertEquals(first.drop(5).take(10), rotated)
        assertEquals(rotated.size, rotated.distinct().size)
    }

    @Test
    fun directPageResearchReturnsImmediatelyForEmptyQueryPlan() {
        assertTrue(PublicHtmlSearch.searchMany(emptyList()).isEmpty())
        assertTrue(PublicHtmlSearch.searchMany(listOf(" ", "\n\t")).isEmpty())
    }

    @Test
    fun translationDoesNotCallAnExternalServiceInApiFreeMode() {
        val failure = runCatching { InternetAssistant.translate("Hello, how are you?", "Urdu") }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("No external translation API was contacted"))
    }

    @Test
    fun textAlreadyInTargetLanguageDoesNotRequireTranslationService() {
        assertEquals("Hello, world.", InternetAssistant.translate("Hello, world.", "English"))
    }

    @Test
    fun curatedSourceDiscoveryUsesTheExpandedPublicPageAllowlist() {
        val domains = TrustedPublicSources.relevantDomains("Pakistan education and universities")
        assertTrue(domains.isNotEmpty())
        assertTrue(domains.all(PublicSourceRegistry::contains))
        assertTrue(PublicSourceRegistry.domainCount >= 500)
    }
}
