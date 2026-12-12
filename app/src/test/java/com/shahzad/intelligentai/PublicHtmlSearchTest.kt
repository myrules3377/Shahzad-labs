package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicHtmlSearchTest {
    @Test
    fun directArticleLookupNormalizesSimpleQuestionSubjects() {
        assertEquals(
            "https://en.wikipedia.org/wiki/Pakistan",
            PublicHtmlSearch.directArticleUrl("what is Pakistan?")?.toString()
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/Pakistan",
            PublicHtmlSearch.directArticleUrl("Pakistan kya hai?")?.toString()
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/Pakistan",
            PublicHtmlSearch.directArticleUrl("kya hai Pakistan?")?.toString()
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/Computer_Science",
            PublicHtmlSearch.directArticleUrl("Computer Science")?.toString()
        )
    }

    @Test
    fun directArticleLookupDoesNotGuessLongQuestions() {
        assertNull(PublicHtmlSearch.directArticleUrl("Explain the complete history and current economy of Pakistan"))
        assertNull(PublicHtmlSearch.directArticleUrl("   "))
    }

    @Test
    fun directArticlePathIsAllowedButWikipediaSearchApiIsBlockedByRobotsPolicy() {
        val robots = """
            User-agent: *
            Disallow: /w/
            Disallow: /api/
            Disallow: /wiki/Special:
        """.trimIndent()
        assertTrue(PublicRobotsPolicy.allows(robots, "/wiki/Pakistan"))
        assertFalse(PublicRobotsPolicy.allows(robots, "/w/api.php?action=query"))
    }

    @Test
    fun robotsMatchingUsesPathWithoutQueryString() {
        assertEquals(
            "/private",
            PublicHtmlSearch.robotsPath(java.net.URL("https://example.org/private?tracking=1"))
        )
    }

    @Test
    fun robotsPolicyNormalizesEncodedUnreservedPathCharacters() {
        val robots = """
            User-agent: *
            Disallow: /private
        """.trimIndent()
        assertFalse(PublicRobotsPolicy.allows(robots, "/%70rivate/account"))
    }

    @Test
    fun robotsPolicyUsesLongestMatchingRuleAndEndAnchor() {
        val robots = """
            User-agent: *
            Disallow: /private*
            Allow: /private/public$
        """.trimIndent()
        assertFalse(PublicRobotsPolicy.allows(robots, "/private/secret"))
        assertTrue(PublicRobotsPolicy.allows(robots, "/private/public"))
        assertFalse(PublicRobotsPolicy.allows(robots, "/private/public/more"))
    }

    @Test
    fun robotsPolicyPrefersSpecificUserAgentGroup() {
        val robots = """
            User-agent: ShahzadPremiumResearchBot
            Disallow: /bot-only
            User-agent: *
            Disallow: /all-agents
        """.trimIndent()
        assertFalse(PublicRobotsPolicy.allows(robots, "/bot-only"))
        assertTrue(PublicRobotsPolicy.allows(robots, "/all-agents"))
    }

    @Test
    fun publicWebPrivacyFilterBlocksSensitivePayloadsButAllowsOrdinaryQuestions() {
        assertFalse(PublicWebClient.canSearchPublicly("My email is learner@example.com"))
        assertFalse(PublicWebClient.canSearchPublicly("Attached content: private document text"))
        assertFalse(PublicWebClient.canSearchPublicly("Bearer eyJabcdefghijk.abcdefghijk.abcdefghij-"))
        assertTrue(PublicWebClient.canSearchPublicly("What is photosynthesis?"))
    }

    @Test
    fun robotsPolicyKeepsEncodedReservedCharactersEncoded() {
        val robots = """
            User-agent: *
            Disallow: /private%2Fadmin
        """.trimIndent()
        assertFalse(PublicRobotsPolicy.allows(robots, "/private%2fadmin/settings"))
        assertTrue(PublicRobotsPolicy.allows(robots, "/private/admin/settings"))
    }

    @Test
    fun relevanceUsesOriginalTopicInsteadOfExpandedQueryAngle() {
        val relevantText = "Police are responsible for public safety and law enforcement. Officers help communities."
        assertTrue(PublicHtmlSearch.isRelevantPage(
            "What is police?",
            "Public safety overview",
            "",
            relevantText
        ))
        assertFalse(PublicHtmlSearch.isRelevantPage(
            "What is police?",
            "Cooking guide",
            "",
            "A recipe explains how to prepare a meal with vegetables and spices."
        ))
    }

    @Test
    fun mergingDirectAndDiscoveredPagesKeepsMultipleIndependentHosts() {
        val pages = listOf(
            PublicPage("Pakistan", "https://en.wikipedia.org/wiki/Pakistan", "", "Pakistan overview."),
            PublicPage("Pakistan facts", "https://www.britannica.com/place/Pakistan", "", "Pakistan geography."),
            PublicPage("Duplicate host", "https://www.en.wikipedia.org/wiki/Pakistan", "", "Duplicate."),
            PublicPage("Government", "https://pakistan.gov.pk/", "", "Government information.")
        )
        val merged = PublicHtmlSearch.mergeUniquePages(pages, 12)
        assertEquals(3, merged.size)
        assertEquals(
            setOf("en.wikipedia.org", "britannica.com", "pakistan.gov.pk"),
            merged.mapNotNull { ResearchSourceIdentity.hostKey(it.url) }.toSet()
        )
    }
}
