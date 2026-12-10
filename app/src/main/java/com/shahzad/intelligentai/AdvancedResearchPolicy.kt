package com.shahzad.intelligentai

/** Shared, bounded research tiers. The Admin setting is stored in the encrypted local vault. */
internal object AdvancedResearchPolicy {
    const val NORMAL_MAX_SOURCES = 8
    const val ADVANCED_MAX_SOURCES = 24
    const val MAX_TOTAL_RESEARCH_SECONDS = 45L

    fun maxSources(advancedEnabled: Boolean): Int =
        if (advancedEnabled) ADVANCED_MAX_SOURCES else NORMAL_MAX_SOURCES
}
