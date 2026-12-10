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

    @Test fun allResearchTiersMapToTheirConfiguredTargets() {
        assertEquals(12, AdvancedResearchPolicy.maxSources("Normal"))
        assertEquals(24, AdvancedResearchPolicy.maxSources("Advanced"))
        assertEquals(50, AdvancedResearchPolicy.maxSources("Pro"))
        assertEquals(100, AdvancedResearchPolicy.maxSources("Deep Research"))
        assertEquals(200, AdvancedResearchPolicy.maxSources("Maximum"))
        assertEquals(75, AdvancedResearchPolicy.maxSources("Custom", 75))
        assertEquals(200, AdvancedResearchPolicy.maxSources("Custom", 999))
        assertEquals(1, AdvancedResearchPolicy.maxSources("Custom", 0))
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
