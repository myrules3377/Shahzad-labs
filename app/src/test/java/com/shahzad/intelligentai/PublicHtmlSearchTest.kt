package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicHtmlSearchTest {
    @Test
    fun searchResultsUnwrapDuckDuckGoRedirectsAndOnlyKeepAllowlistedHttpsPages() {
        val html = """
            <div class="result">
              <a class="result__a" href="https://duckduckgo.com/l/?uddg=https%3A%2F%2Fen.wikipedia.org%2Fwiki%2FPakistan">Pakistan - Wikipedia</a>
              <a class="result__snippet">Pakistan is a country in South Asia with a rich history.</a>
            </div>
            <div class="result">
              <a class="result__a" href="https://unknown.example/article">Unknown website</a>
            </div>
            <div class="result">
              <a class="result__a" href="http://en.wikipedia.org/wiki/Pakistan">Insecure result</a>
            </div>
            <div class="result">
              <a class="result__a" href="https://en.wikipedia.org:8443/wiki/Pakistan">Nonstandard port</a>
            </div>
        """.trimIndent()

        val results = PublicHtmlSearch.parseSearchResults(html, java.net.URL("https://html.duckduckgo.com/html/"))

        assertEquals(1, results.size)
        assertEquals("https://en.wikipedia.org/wiki/Pakistan", results.single().url)
        assertEquals("Pakistan - Wikipedia", results.single().title)
        assertTrue(results.single().snippet.contains("South Asia"))
    }

    @Test
    fun bingRssResultsAreFilteredToAllowlistedHttpsPages() {
        val xml = """
            <rss><channel>
              <item>
                <title>Pakistan overview</title>
                <link>https://en.wikipedia.org/wiki/Pakistan</link>
                <description>Pakistan is a country in South Asia.</description>
              </item>
              <item>
                <title>Unlisted source</title>
                <link>https://unknown.example/article</link>
                <description>Not an approved domain.</description>
              </item>
              <item>
                <title>Insecure source</title>
                <link>http://en.wikipedia.org/wiki/Pakistan</link>
                <description>Must be ignored.</description>
              </item>
            </channel></rss>
        """.trimIndent()

        val results = PublicHtmlSearch.parseBingRssResults(xml, java.net.URL("https://www.bing.com/search?format=rss"))

        assertEquals(1, results.size)
        assertEquals("Pakistan overview", results.single().title)
        assertTrue(results.single().snippet.contains("South Asia"))
    }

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
    fun searchSnippetAloneCannotMakeAnUnrelatedFetchedPageCountAsEvidence() {
        assertFalse(PublicHtmlSearch.isRelevantPage(
            "Pakistan history culture",
            "General travel advice",
            "Pakistan history and culture overview",
            "This page explains how to plan a comfortable holiday and pack a travel bag."
        ))
        assertTrue(PublicHtmlSearch.isRelevantPage(
            "Pakistan history culture",
            "General history overview",
            "Pakistan history and culture overview",
            "This page gives a general history overview and discusses major cultural developments in Pakistan."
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
