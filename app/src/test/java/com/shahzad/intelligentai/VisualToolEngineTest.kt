package com.shahzad.intelligentai

import org.junit.Assert.assertTrue
import org.junit.Test

class VisualToolEngineTest {
    @Test
    fun imagePromptIncludesUserBriefAndStatesItsOutputIsOnlyADraft() {
        val result = VisualToolEngine.buildImagePrompt("School science poster")
        assertTrue(result.contains("School science poster"))
        assertTrue(result.contains("not an image-generation result"))
    }

    @Test
    fun diagramPreservesUrduAndRomanUrduNodeText() {
        val result = VisualToolEngine.buildDiagramText("شروع\nData collect karein\nنتیجہ")
        assertTrue(result.contains("شروع"))
        assertTrue(result.contains("نتیجہ"))
        assertTrue(result.contains("Data collect karein"))
    }

    @Test
    fun assetChecklistIncludesLicensingAndAccessibilityChecks() {
        val result = VisualToolEngine.makeAssetChecklist("Student app")
        assertTrue(result.contains("Source/licence"))
        assertTrue(result.contains("Accessible alt text"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankImagePromptIsRejected() {
        VisualToolEngine.buildImagePrompt(" ")
    }
}
