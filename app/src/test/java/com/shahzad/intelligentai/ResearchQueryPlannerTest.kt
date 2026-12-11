package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchQueryPlannerTest {
    @Test
    fun createsBoundedGeneralPlanAndPreservesOriginalQuestion() {
        val plan = ResearchQueryPlanner.plan("  What is photosynthesis?  ")
        assertEquals("What is photosynthesis", plan.originalQuestion)
        assertEquals("definition", plan.intent)
        assertEquals(4, plan.queries.size)
        assertEquals(plan.originalQuestion, plan.queries.first())
        assertTrue(plan.queries[1].contains("key concepts"))
    }

    @Test
    fun comparisonIntentCreatesComparisonFocusedQueries() {
        val plan = ResearchQueryPlanner.plan("Compare solar and wind energy")
        assertEquals("comparison", plan.intent)
        assertTrue(plan.queries.any { it.contains("key differences") })
    }

    @Test
    fun currentIntentPrioritizesDatedOfficialInformation() {
        val plan = ResearchQueryPlanner.plan("Latest Pakistan education policy")
        assertEquals("current", plan.intent)
        assertTrue(plan.queries.any { it.contains("official updates") })
    }

    @Test
    fun queryCountIsAlwaysBoundedAndDuplicateFree() {
        val plan = ResearchQueryPlanner.plan("Pakistan", maxQueries = 200)
        assertEquals(4, plan.queries.size)
        assertEquals(plan.queries.size, plan.queries.map { it.lowercase() }.distinct().size)
    }

    @Test
    fun shortSubjectExpandsIntoDistinctResearchAngles() {
        val plan = ResearchQueryPlanner.plan("Pakistan")
        assertEquals("general", plan.intent)
        assertEquals(4, plan.queries.size)
        assertTrue(plan.queries.first() == "Pakistan")
        assertTrue(plan.queries.any { it.contains("overview") })
        assertTrue(plan.queries.any { it.contains("examples") })
        assertEquals(plan.queries.size, plan.queries.map { it.lowercase() }.distinct().size)
    }

    @Test
    fun definitionPlanIncludesDefinitionExamplesAndPracticalApplications() {
        val plan = ResearchQueryPlanner.plan("What is police?")
        assertEquals("definition", plan.intent)
        assertEquals(4, plan.queries.size)
        assertTrue(plan.queries.any { it.contains("simple examples") })
        assertTrue(plan.queries.any { it.contains("practical applications") })
    }

    @Test
    fun blankQuestionProducesNoQueries() {
        val plan = ResearchQueryPlanner.plan("   ")
        assertEquals("empty", plan.intent)
        assertTrue(plan.queries.isEmpty())
    }

    @Test
    fun romanUrduComparisonAndHistoryPromptsGetFocusedPlans() {
        val comparison = ResearchQueryPlanner.plan("Solar aur wind energy ka muqabla")
        val history = ResearchQueryPlanner.plan("Pakistan ki tareekh kya hai")
        val causes = ResearchQueryPlanner.plan("Pollution ke asraat kya hain")

        assertEquals("comparison", comparison.intent)
        assertTrue(comparison.queries.any { it.contains("key differences") })
        assertEquals("historical", history.intent)
        assertTrue(history.queries.any { it.contains("historical background") })
        assertEquals("causes_effects", causes.intent)
        assertTrue(causes.queries.any { it.contains("main causes") })
    }
}
