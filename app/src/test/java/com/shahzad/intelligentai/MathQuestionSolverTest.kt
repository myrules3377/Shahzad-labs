package com.shahzad.intelligentai

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathQuestionSolverTest {
    @Test
    fun solvesQuadraticEmbeddedInNaturalLanguage() {
        val answer = MathQuestionSolver.solve("solve this: x^2 + 3x + 2 = 0", "Roman Urdu")
        assertNotNull(answer)
        assertTrue(answer!!.contains("x₁ = -1"))
        assertTrue(answer.contains("x₂ = -2"))
    }

    @Test
    fun solvesEquationWithTwoPositiveRoots() {
        val answer = MathQuestionSolver.solve("2x^2 - 3x + 1 = 0", "Roman Urdu")
        assertNotNull(answer)
        assertTrue(answer!!.contains("x₁ = 1"))
        assertTrue(answer.contains("x₂ = 0.5"))
    }

    @Test
    fun identifiesRepeatedRoot() {
        val answer = MathQuestionSolver.solve("x^2 - 4x + 4 = 0", "Roman Urdu")
        assertNotNull(answer)
        assertTrue(answer!!.contains("x = 2"))
    }

    @Test
    fun handlesParameterEquationWithoutGuessingParameterValue() {
        val answer = MathQuestionSolver.solve("x^2 + 3b + 21 = 0", "Roman Urdu")
        assertNotNull(answer)
        assertTrue(answer!!.contains("b ≤ -7"))
        assertTrue(answer.contains("b ki value chahiye"))
    }
}
