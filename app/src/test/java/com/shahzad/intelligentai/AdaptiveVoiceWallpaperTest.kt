package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveVoiceWallpaperTest {
    @Test fun defaultUsageUsesSeventyPercentBaseline() {
        val usage = VoiceWallpaperUsage(0, 0)
        assertEquals(70, AdaptiveVoiceWallpaper.primaryProbabilityPercent(usage))
        assertEquals(AdaptiveVoiceWallpaper.PRIMARY_ID, AdaptiveVoiceWallpaper.choose(usage, 69))
        assertEquals(AdaptiveVoiceWallpaper.BOYS_FAVORITE_ID, AdaptiveVoiceWallpaper.choose(usage, 70))
    }

    @Test fun regularVoiceUsageIncreasesPrimaryWallpaperPriority() {
        val usage = VoiceWallpaperUsage(6, 1)
        assertEquals(85, AdaptiveVoiceWallpaper.primaryProbabilityPercent(usage))
        assertEquals(AdaptiveVoiceWallpaper.PRIMARY_ID, AdaptiveVoiceWallpaper.choose(usage, 84))
        assertEquals(AdaptiveVoiceWallpaper.BOYS_FAVORITE_ID, AdaptiveVoiceWallpaper.choose(usage, 85))
    }

    @Test fun lowUsageOrFrequentCancellationPrefersBoysFavorite() {
        assertEquals(30, AdaptiveVoiceWallpaper.primaryProbabilityPercent(VoiceWallpaperUsage(1, 0)))
        assertEquals(30, AdaptiveVoiceWallpaper.primaryProbabilityPercent(VoiceWallpaperUsage(2, 4)))
        assertEquals(AdaptiveVoiceWallpaper.BOYS_FAVORITE_ID,
            AdaptiveVoiceWallpaper.choose(VoiceWallpaperUsage(1, 0), 30))
    }

    @Test fun deletedPrimaryWallpaperIsNeverSelected() {
        val usage = VoiceWallpaperUsage(20, 0, primaryWallpaperDeleted = true)
        assertEquals(0, AdaptiveVoiceWallpaper.primaryProbabilityPercent(usage))
        assertEquals(AdaptiveVoiceWallpaper.BOYS_FAVORITE_ID, AdaptiveVoiceWallpaper.choose(usage, 0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidRandomInputIsRejected() {
        AdaptiveVoiceWallpaper.choose(VoiceWallpaperUsage(0, 0), 100)
    }
}
