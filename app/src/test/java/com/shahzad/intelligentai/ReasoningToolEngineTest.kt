package com.shahzad.intelligentai

import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningToolEngineTest {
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

    @Test(expected = IllegalArgumentException::class)
    fun blankInputIsRejected() {
        ReasoningToolEngine.run(96, "   ")
    }
}
