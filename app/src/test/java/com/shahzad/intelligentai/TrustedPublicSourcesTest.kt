package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustedPublicSourcesTest {
    @Test
    fun directoryContainsAtLeast500UniquePublicSites() {
        assertTrue(TrustedPublicSources.all.size >= 500)
        assertEquals(TrustedPublicSources.all.size, TrustedPublicSources.all.map { it.domain }.distinct().size)
    }

    @Test
    fun queryRoutingSelectsRelevantPrimarySourceDomains() {
        assertTrue(TrustedPublicSources.relevantDomains("AI machine learning models").any { it == "ai.google.dev" })
        assertTrue(TrustedPublicSources.relevantDomains("Pakistan university education").any { it == "sukkur-iba.edu.pk" })
    }

    @Test
    fun generalAndShortTopicsRetainIndependentReferenceSources() {
        val pakistan = TrustedPublicSources.relevantDomains("Pakistan")
        val police = TrustedPublicSources.relevantDomains("police")
        assertTrue(pakistan.any { it == "wikipedia.org" })
        assertTrue(pakistan.any { it == "britannica.com" })
        assertTrue(police.any { it == "wikipedia.org" })
        assertTrue(police.any { it == "britannica.com" })
    }

    @Test
    fun restoresUserSubmittedDomainsForSearchCandidatePriority() {
        assertTrue(PublicSourceRegistry.domainCount >= 900)
        assertTrue(PublicSourceRegistry.contains("www.youtube.com"))
        assertTrue(PublicSourceRegistry.contains("googleapis.com"))
        assertTrue(PublicSourceRegistry.contains("cloudflareinsights.com"))
        assertTrue(
            PublicSourceRegistry.searchPriority("https://www.youtube.com/watch") <
                PublicSourceRegistry.searchPriority("https://unlisted.example/article")
        )
    }

    @Test
    fun restoresSubmittedWebsiteDirectoryAndRanksItsDomains() {
        assertTrue(PublicSourceRegistry.domainCount >= 900)
        assertTrue(PublicSourceRegistry.contains("www.youtube.com"))
        assertTrue(PublicSourceRegistry.contains("googleapis.com"))
        assertTrue(PublicSourceRegistry.contains("cloudflareinsights.com"))
        assertTrue(
            PublicSourceRegistry.searchPriority("https://www.youtube.com/watch") <
                PublicSourceRegistry.searchPriority("https://unlisted.example/article")
        )
    }

    @Test
    fun recognizesTrustedDomainsAndTheirSubdomains() {
        assertNotNull(TrustedPublicSources.find("https://www.who.int/news-room"))
        assertNotNull(TrustedPublicSources.find("https://plato.stanford.edu/entries/democracy/"))
        assertNull(TrustedPublicSources.find("https://example.com/article"))
    }

    @Test
    fun ranksCuratedSourcesAheadOfUnlistedPublicResults() {
        assertEquals(1, TrustedPublicSources.rank("https://www.un.org/about-us"))
        assertEquals(0, TrustedPublicSources.rank("https://example.com/article"))
    }
}
