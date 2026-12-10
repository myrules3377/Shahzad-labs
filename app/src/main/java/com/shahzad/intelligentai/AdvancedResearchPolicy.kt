package com.shahzad.intelligentai

/** Explicit live-web research tiers. Counts are retrieval targets, not guarantees that sites respond. */
internal object AdvancedResearchPolicy {
    const val NORMAL_MAX_SOURCES = 12
    const val ADVANCED_MAX_SOURCES = 24
    const val PRO_MAX_SOURCES = 50
    const val DEEP_RESEARCH_MAX_SOURCES = 100
    const val MAXIMUM_MAX_SOURCES = 200
    const val MAX_TOTAL_RESEARCH_SECONDS = 180L

    val modes = listOf("Normal", "Advanced", "Pro", "Deep Research", "Maximum", "Custom")

    fun maxSources(mode: String, custom: Int = NORMAL_MAX_SOURCES): Int = when (mode) {
        "Advanced" -> ADVANCED_MAX_SOURCES
        "Pro" -> PRO_MAX_SOURCES
        "Deep Research" -> DEEP_RESEARCH_MAX_SOURCES
        "Maximum" -> MAXIMUM_MAX_SOURCES
        "Custom" -> custom.coerceIn(1, MAXIMUM_MAX_SOURCES)
        else -> NORMAL_MAX_SOURCES
    }

    @Deprecated("Use an explicit research mode")
    fun maxSources(advancedEnabled: Boolean): Int =
        if (advancedEnabled) ADVANCED_MAX_SOURCES else NORMAL_MAX_SOURCES
}
