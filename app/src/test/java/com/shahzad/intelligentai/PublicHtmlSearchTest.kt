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
    fun robotsPolicyKeepsEncodedReservedCharactersEncoded() {
        val robots = """
            User-agent: *
            Disallow: /private%2Fadmin
        """.trimIndent()
        assertFalse(PublicRobotsPolicy.allows(robots, "/private%2fadmin/settings"))
        assertTrue(PublicRobotsPolicy.allows(robots, "/private/admin/settings"))
    }

}
