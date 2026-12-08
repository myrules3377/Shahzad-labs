package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlobalWallpaperRotationTest {
    @Test fun newlyUploadedSharedWallpaperIsEligibleImmediately() {
        val selected = GlobalWallpaperRotation.chooseCandidate(
            candidates = listOf("ocean", "girls_favorite", "shared_new_upload"),
            recent = listOf("ocean", "girls_favorite"),
            seed = 42L
        )
        assertEquals("shared_new_upload", selected)
    }

    @Test fun recentWallpapersAreSkippedWhenFreshChoicesExist() {
        val selected = GlobalWallpaperRotation.chooseCandidate(
            candidates = listOf("ocean", "girls_favorite", "shared_1", "shared_2"),
            recent = listOf("ocean", "girls_favorite", "shared_1"),
            seed = 10L
        )
        assertEquals("shared_2", selected)
    }

    @Test fun adminDefaultRemainsPreferredWhileOtherWallpapersCanRotate() {
        assertEquals(
            "shared_admin_default",
            GlobalWallpaperRotation.chooseCandidate(
                candidates = listOf("ocean", "shared_admin_default", "shared_new"),
                recent = listOf("shared_admin_default"),
                seed = 1L,
                preferredId = "shared_admin_default",
                preferredPercent = 100
            )
        )
        assertEquals(
            "shared_new",
            GlobalWallpaperRotation.chooseCandidate(
                candidates = listOf("ocean", "shared_admin_default", "shared_new"),
                recent = listOf("shared_admin_default", "ocean"),
                seed = 99L,
                preferredId = "shared_admin_default",
                preferredPercent = 0
            )
        )
    }

    @Test fun emptyCatalogDoesNotProduceAnInvalidWallpaperId() {
        assertNull(GlobalWallpaperRotation.chooseCandidate(emptyList(), emptyList(), 1L))
    }

    @Test fun duplicateWallpaperIdsAreCollapsed() {
        assertEquals(
            "shared_1",
            GlobalWallpaperRotation.chooseCandidate(listOf("shared_1", "shared_1"), listOf("shared_1"), 2L)
        )
    }
}
