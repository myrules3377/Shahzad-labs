package com.shahzad.intelligentai

import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicHtmlSearchDiscoveryTest {
    @Test
    fun sitemapLocEntriesAreResolvedAndRestrictedToTheSameHttpsHost() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
              <url><loc>https://example.org/research/one</loc></url>
              <url><loc>/research/two</loc></url>
              <url><loc>http://example.org/insecure</loc></url>
              <url><loc>https://other.example/research/three</loc></url>
              <url><loc>https://user:pass@example.org/private</loc></url>
              <url><loc>https://example.org:8443/nonstandard</loc></url>
            </urlset>
        """.trimIndent()

        val found = PublicHtmlSearch.parseDiscoveryDocument(xml, URL("https://example.org/sitemap.xml"))

        assertEquals(listOf(
            "https://example.org/research/one",
            "https://example.org/research/two"
        ), found.map { it.toString() })
    }

    @Test
    fun rssAndAtomLinksAreParsedWithoutTreatingFeedTextAsEvidence() {
        val rss = """
            <rss version="2.0"><channel>
              <item><title>Research One</title><link>https://example.org/articles/one</link></item>
            </channel></rss>
        """.trimIndent()
        val atom = """
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry><title>Research Two</title><link href="https://example.org/articles/two"/></entry>
            </feed>
        """.trimIndent()

        val rssLinks = PublicHtmlSearch.parseDiscoveryDocument(rss, URL("https://example.org/feed"))
        val atomLinks = PublicHtmlSearch.parseDiscoveryDocument(atom, URL("https://example.org/atom.xml"))

        assertEquals("https://example.org/articles/one", rssLinks.single().toString())
        assertEquals("https://example.org/articles/two", atomLinks.single().toString())
    }

    @Test
    fun duplicateDiscoveredLinksAreRemovedAndResultsAreBounded() {
        val entries = (1..30).joinToString("") { "<url><loc>https://example.org/p/$it</loc></url>" }
        val xml = "<urlset>$entries<url><loc>https://example.org/p/1</loc></url></urlset>"

        val found = PublicHtmlSearch.parseDiscoveryDocument(xml, URL("https://example.org/sitemap.xml"))

        assertEquals(30, found.size)
        assertEquals(found.size, found.map { it.toString() }.distinct().size)
        assertTrue(found.all { it.host == "example.org" && it.protocol == "https" })
    }

    @Test
    fun internalLinksStayOnSameHttpsHostAndExcludeAccountOrStaticPaths() {
        val html = """
            <html><body>
              <a href="/articles/one#section">One</a>
              <a href="https://example.org/articles/one">Duplicate</a>
              <a href="/articles/two?ref=home">Two</a>
              <a href="https://other.example/articles/three">External</a>
              <a href="/login">Login</a>
              <a href="/download/paper.pdf">PDF</a>
              <a href="javascript:void(0)">Script</a>
              <a href="https://user:pass@example.org/private">Credentials</a>
              <a href="https://example.org:8443/alternate">Port</a>
            </body></html>
        """.trimIndent()

        val found = PublicHtmlSearch.parseInternalLinks(html, URL("https://example.org/index.html"))

        assertEquals(listOf(
            "https://example.org/articles/one",
            "https://example.org/articles/two?ref=home"
        ), found.map { it.toString() })
    }
}
