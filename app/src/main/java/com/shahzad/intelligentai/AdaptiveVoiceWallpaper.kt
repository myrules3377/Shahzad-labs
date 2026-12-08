package com.shahzad.intelligentai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Deterministic, AI-free voice wallpaper policy.
 * Usage is stored locally per account as timestamps; only the last seven days
 * are counted. A user can hide the primary avatar, which selects Boys Favorite.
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
    private const val WINDOW_MS = 7L * 24L * 60L * 60L * 1000L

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

    fun choose(usage: VoiceWallpaperUsage, randomPercent: Int): String {
        require(randomPercent in 0..99) { "randomPercent 0..99 hona chahiye." }
        return if (randomPercent < primaryProbabilityPercent(usage)) PRIMARY_ID else BOYS_FAVORITE_ID
    }

    fun loadUsage(vault: SecureVault, userId: String, now: Long = System.currentTimeMillis()): VoiceWallpaperUsage {
        val key = usageKey(userId)
        val stored = runCatching { JSONObject(vault.get(key) ?: "{}") }.getOrElse { JSONObject() }
        val completed = recentCount(stored.optJSONArray("completed"), now)
        val cancelled = recentCount(stored.optJSONArray("cancelled"), now)
        return VoiceWallpaperUsage(
            completedSessionsLast7Days = completed,
            cancelledSessionsLast7Days = cancelled,
            primaryWallpaperDeleted = vault.get(hiddenKey(userId)) == "true"
        )
    }

    fun recordSession(vault: SecureVault, userId: String, completed: Boolean, now: Long = System.currentTimeMillis()) {
        val key = usageKey(userId)
        val stored = runCatching { JSONObject(vault.get(key) ?: "{}") }.getOrElse { JSONObject() }
        val field = if (completed) "completed" else "cancelled"
        val old = stored.optJSONArray(field) ?: JSONArray()
        val cutoff = now - WINDOW_MS
        val fresh = JSONArray()
        for (i in 0 until old.length()) {
            val timestamp = old.optLong(i, 0L)
            if (timestamp in cutoff..now) fresh.put(timestamp)
        }
        fresh.put(now)
        stored.put(field, fresh)
        vault.put(key, stored.toString())
    }

    fun hidePrimary(vault: SecureVault, userId: String) {
        vault.put(hiddenKey(userId), "true")
    }

    private fun recentCount(values: JSONArray?, now: Long): Int {
        if (values == null) return 0
        val cutoff = now - WINDOW_MS
        return (0 until values.length()).count { values.optLong(it, 0L) in cutoff..now }
    }

    private fun usageKey(userId: String) = "voice_wallpaper_usage_$userId"
    private fun hiddenKey(userId: String) = "voice_primary_hidden_$userId"
}
