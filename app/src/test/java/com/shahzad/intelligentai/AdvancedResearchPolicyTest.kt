package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedResearchPolicyTest {
    @Test fun normalAndAdvancedLimitsAreBounded() {
        assertEquals(12, AdvancedResearchPolicy.maxSources(false))
        assertEquals(24, AdvancedResearchPolicy.maxSources(true))
    }

    @Test fun ordinaryQuestionsDoNotStartResearchWithoutPerMessageOptIn() {
        assertFalse(AdvancedResearchPolicy.shouldRunResearch(false, "what is Pakistan"))
        assertFalse(AdvancedResearchPolicy.shouldRunResearch(false, "search online for current Flutter release"))
        assertTrue(AdvancedResearchPolicy.shouldRunResearch(true, "what is Pakistan"))
        assertTrue(AdvancedResearchPolicy.shouldRunResearch(true, "Pakistan"))
        assertTrue(AdvancedResearchPolicy.shouldRunResearch(true, "Science"))
        assertTrue(AdvancedResearchPolicy.shouldRunResearch(true, "police"))
        assertFalse(AdvancedResearchPolicy.shouldRunResearch(true, "how are you"))
        assertTrue(AdvancedResearchPolicy.shouldRunResearch(true, "latest admission deadline"))
        assertFalse(AdvancedResearchPolicy.shouldRunResearch(true, "hello"))
    }

    @Test fun shortFactualQuestionsPreserveTheSelectedResearchTier() {
        assertEquals("Custom", AdvancedResearchPolicy.effectiveMode("Custom", "what is Pakistan?"))
        assertEquals("Advanced Pro", AdvancedResearchPolicy.effectiveMode("Advanced Pro", "what is police"))
        assertEquals("Pro", AdvancedResearchPolicy.effectiveMode("Pro", "Pakistan kya hai?"))
        assertEquals("Custom", AdvancedResearchPolicy.effectiveMode("Custom", "deep research the historical impact of AI on education"))
        assertEquals("Advanced", AdvancedResearchPolicy.effectiveMode("Advanced", "compare the causes and effects of two education policies in detail"))
    }

    @Test fun shortEntityPromptsPreserveTheSelectedResearchTier() {
        assertEquals("Custom", AdvancedResearchPolicy.effectiveMode("Custom", "Pakistan"))
        assertEquals("Custom", AdvancedResearchPolicy.effectiveMode("Custom", "Pakistan means"))
        assertEquals("Advanced Pro", AdvancedResearchPolicy.effectiveMode("Advanced Pro", "what's Science?"))
        assertEquals("Pro", AdvancedResearchPolicy.effectiveMode("Pro", "science"))
        assertEquals("Custom", AdvancedResearchPolicy.effectiveMode("Custom", "deep research the history of Pakistan"))
    }

    @Test fun explicitResearchModeRequiresTheSelectedTargetForEveryTier() {
        assertFalse(AdvancedResearchPolicy.requiresCompleteTarget(false, "Normal"))
        assertTrue(AdvancedResearchPolicy.requiresCompleteTarget(true, "Normal"))
        assertTrue(AdvancedResearchPolicy.requiresCompleteTarget(true, "Advanced"))
        assertTrue(AdvancedResearchPolicy.requiresCompleteTarget(true, "Custom"))
    }

    @Test fun researchDeadlineIsBoundedToTwentyTwoSeconds() {
        assertEquals(22L, AdvancedResearchPolicy.MAX_TOTAL_RESEARCH_SECONDS)
    }

    @Test fun allResearchTiersMapToTheirConfiguredTargets() {
        assertEquals(12, AdvancedResearchPolicy.maxSources("Normal"))
        assertEquals(24, AdvancedResearchPolicy.maxSources("Advanced"))
        assertEquals(50, AdvancedResearchPolicy.maxSources("Pro"))
        assertEquals(100, AdvancedResearchPolicy.maxSources("Advanced Pro"))
        assertEquals(200, AdvancedResearchPolicy.maxSources("Custom"))
    }

    @Test fun sourceCountingRequiresUniqueCaseInsensitiveHttpsHosts() {
        val sources = listOf(
            ResearchSource("First", "https://www.Example.org/a", "Relevant page text", "public-web-verified"),
            ResearchSource("Duplicate host", "https://example.org/b", "Other relevant page text", "public-web-verified"),
            ResearchSource("Second", "https://docs.example.net/page", "Another relevant page", "public-web-verified"),
            ResearchSource("Insecure", "http://unsafe.example.com/page", "Must not count", "public-web")
        )
        val unique = ResearchSourceIdentity.uniqueByHost(sources)
        assertEquals(2, unique.size)
        assertEquals("First", unique.first().title)
    }

    @Test fun robotsUsesLongestMatchingRuleAndAllowWinsTie() {
        val rules = """
            User-agent: *
            Disallow: /private
            Allow: /private/public
        """.trimIndent()
        assertFalse(PublicRobotsPolicy.allows(rules, "/private/account"))
        assertTrue(PublicRobotsPolicy.allows(rules, "/private/public/article"))
    }

    @Test fun robotsSupportsSeparateAgentGroupsAndWildcard() {
        val rules = """
            User-agent: OtherBot
            Disallow: /
            User-agent: *
            Disallow: /blocked
        """.trimIndent()
        assertTrue(PublicRobotsPolicy.allows(rules, "/open"))
        assertFalse(PublicRobotsPolicy.allows(rules, "/blocked/page"))
    }

    @Test fun emptyDisallowDoesNotBlockAndUnknownAgentsAreAllowed() {
        assertTrue(PublicRobotsPolicy.allows("User-agent: *\nDisallow:", "/anything"))
        assertTrue(PublicRobotsPolicy.allows("User-agent: OtherBot\nDisallow: /", "/anything"))
    }
}
