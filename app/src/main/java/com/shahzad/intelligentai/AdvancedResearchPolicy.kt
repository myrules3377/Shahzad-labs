package com.shahzad.intelligentai

/** Shared, bounded research tiers. The Admin setting is stored in the encrypted local vault. */
internal object AdvancedResearchPolicy {
    // Even the standard online mode performs multi-source research; Advanced raises coverage further.
    const val NORMAL_MAX_SOURCES = 12
    const val ADVANCED_MAX_SOURCES = 24
    const val MAX_TOTAL_RESEARCH_SECONDS = 90L

    fun maxSources(advancedEnabled: Boolean): Int =
        if (advancedEnabled) ADVANCED_MAX_SOURCES else NORMAL_MAX_SOURCES
}
