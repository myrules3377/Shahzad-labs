package com.shahzad.intelligentai

/**
 * Deterministic, AI-free voice wallpaper policy.
 *
 * The 70% value is the baseline probability for the primary voice artwork.
 * High completed voice usage raises that probability; low completion or
 * frequent cancellations lowers it so the Admin's "Boys Favorite" wallpaper
 * becomes more visible. A user deletion always opts out of the primary art.
 *
 * Call once when a voice session UI is opened, not on every recomposition.
 */
data class VoiceWallpaperUsage(
    val completedSessionsLast7Days: Int,
    val cancelledSessionsLast7Days: Int,
    val primaryWallpaperDeleted: Boolean = false
)

object AdaptiveVoiceWallpaper {
    const val PRIMARY_ID = "voice_avatar_primary"
    const val BOYS_FAVORITE_ID = "boys_favorite"
    const val BASE_PRIMARY_PERCENT = 70

    fun primaryProbabilityPercent(usage: VoiceWallpaperUsage): Int {
        if (usage.primaryWallpaperDeleted) return 0
        val completed = usage.completedSessionsLast7Days.coerceAtLeast(0)
        val cancelled = usage.cancelledSessionsLast7Days.coerceAtLeast(0)
        val total = completed + cancelled
        if (total == 0) return BASE_PRIMARY_PERCENT

        val completionRate = completed.toDouble() / total.toDouble()
        return when {
            completed >= 5 && completionRate >= 0.75 -> 85
            completed <= 1 || completionRate < 0.40 -> 30
            else -> BASE_PRIMARY_PERCENT
        }
    }

    /**
     * randomPercent must be in 0..99. Injection makes selection reproducible
     * in unit tests and avoids hidden AI/network dependencies.
     */
    fun choose(usage: VoiceWallpaperUsage, randomPercent: Int): String {
        require(randomPercent in 0..99) { "randomPercent 0..99 hona chahiye." }
        val primaryChance = primaryProbabilityPercent(usage)
        return if (randomPercent < primaryChance) PRIMARY_ID else BOYS_FAVORITE_ID
    }
}
