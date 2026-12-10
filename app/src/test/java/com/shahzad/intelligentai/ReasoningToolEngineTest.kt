package com.shahzad.intelligentai

import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningToolEngineTest {
    @Test
    fun everyRegisteredReasoningToolHasAWorkingOfflineAdapter() {
        for (number in 86..104) {
            val input = if (number == 94) "three switches and three bulbs" else "Example topic: logic, assumptions, steps, and evidence. Sequence: 2, 4, 6, 8."
            val result = runCatching { ReasoningToolEngine.run(number, input) }
                .getOrElse { throw AssertionError("Reasoning tool $number failed: ${it.message}", it) }
            assertTrue("Reasoning tool $number returned an empty result", result.isNotBlank())
        }
    }

    @Test
    fun arithmeticSequenceComputesNextTerm() {
        val result = ReasoningToolEngine.run(96, "2, 4, 6, 8")
        assertTrue(result.contains("constant difference of 2"))
        assertTrue(result.contains("Next term under this rule: 10"))
    }

    @Test
    fun geometricSequenceComputesNextTerm() {
        val result = ReasoningToolEngine.run(96, "3, 6, 12, 24")
        assertTrue(result.contains("constant ratio of 2"))
        assertTrue(result.contains("Next term under this rule: 48"))
    }

    @Test
    fun quadraticSequenceComputesNextTerm() {
        val result = ReasoningToolEngine.run(96, "1, 4, 9, 16")
        assertTrue(result.contains("constant second difference of 2"))
        assertTrue(result.contains("Next term under this rule: 25"))
    }

    @Test
    fun shortSequenceDoesNotPretendToHaveUniqueAnswer() {
        val result = ReasoningToolEngine.run(96, "2, 4, 6")
        assertTrue(result.contains("At least four numeric terms"))
        assertTrue(!result.contains("Next term under this rule:"))
    }

    @Test
    fun examQuickSynthesizerExtractsSuppliedFactsInsteadOfReturningPlaceholders() {
        val result = ReasoningToolEngine.run(
            91,
            "Photosynthesis is the process by which green plants make glucose. Plants use sunlight, water and carbon dioxide. Oxygen is released during photosynthesis."
        )
        assertTrue(result.contains("Photosynthesis is the process"))
        assertTrue(result.contains("Plants use sunlight"))
        assertTrue(result.contains("Oxygen is released"))
        assertTrue(!result.contains("Write the one-sentence definition here"))
    }

    @Test
    fun informationStructurerRecognizesRomanUrduAndUrdu() {
        val result = ReasoningToolEngine.run(
            87,
            "Photosynthesis ka matlab hai plants ka food banana. Yeh kyun zaroori hai? Yeh process sunlight ke zariye hota hai.\nیہ پودوں کے لیے اہم عمل ہے۔"
        )
        assertTrue(result.contains("Photosynthesis ka matlab"))
        assertTrue(result.contains("kyun zaroori"))
        assertTrue(result.contains("sunlight ke zariye"))
        assertTrue(result.contains("یہ پودوں کے لیے"))
    }

    @Test
    fun fastExplanationCompressorExtractsKeySentencesAndCaveats() {
        val result = ReasoningToolEngine.run(
            102,
            "Photosynthesis converts light energy into chemical energy. Chlorophyll absorbs sunlight. Plants use water and carbon dioxide to make glucose. Oxygen is released as a by-product. However, the process depends on light and suitable conditions."
        )
        assertTrue(result.contains("Photosynthesis converts light energy"))
        assertTrue(result.contains("However, the process depends on light"))
        assertTrue(result.contains("CONCISE VERSION"))
    }

    @Test
    fun contextWeaverExtractsExplicitDecisionsConstraintsAndQuestions() {
        val result = ReasoningToolEngine.run(
            90,
            "Goal: create a student app.\nWe decided to use local storage.\nMust not expose API keys.\nNeed to know whether Google Drive is configured?"
        )
        assertTrue(result.contains("We decided to use local storage"))
        assertTrue(result.contains("Must not expose API keys"))
        assertTrue(result.contains("Need to know whether Google Drive is configured?"))
        assertTrue(result.contains("does not read hidden chats"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankInputIsRejected() {
        ReasoningToolEngine.run(96, "   ")
    }
}
