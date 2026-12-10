package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustedPublicSourcesTest {
    @Test
    fun directoryContainsAtLeast250UniquePublicSites() {
        assertTrue(TrustedPublicSources.all.size >= 250)
        assertEquals(TrustedPublicSources.all.size, TrustedPublicSources.all.map { it.domain }.distinct().size)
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
