package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResearchSourceIdentityTest {
    @Test
    fun canonicalHostIdentityNormalizesWwwAndDeduplicatesHostVariants() {
        assertEquals("wikipedia.org", ResearchSourceIdentity.hostKey("https://www.wikipedia.org/wiki/Pakistan"))
        val unique = ResearchSourceIdentity.uniqueByHost(
            listOf(
                ResearchSource("A", "https://wikipedia.org/wiki/A", "text", "public-web-verified"),
                ResearchSource("B", "https://www.wikipedia.org/wiki/B", "text", "public-web-verified"),
                ResearchSource("C", "https://reuters.com/world", "text", "public-web-verified")
            )
        )
        assertEquals(listOf("https://wikipedia.org/wiki/A", "https://reuters.com/world"), unique.map { it.location })
    }

    @Test
    fun canonicalHostIdentityRejectsUnsafeOrNonstandardUrls() {
        assertNull(ResearchSourceIdentity.hostKey("http://wikipedia.org/wiki/Pakistan"))
        assertNull(ResearchSourceIdentity.hostKey("https://user:pass@wikipedia.org/wiki/Pakistan"))
        assertNull(ResearchSourceIdentity.hostKey("https://wikipedia.org:8443/wiki/Pakistan"))
        assertNull(ResearchSourceIdentity.hostKey("not a URL"))
    }
}
