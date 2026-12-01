package com.shahzad.intelligentai

import java.util.Locale
import kotlin.math.sqrt

/** Deterministic school-level quadratic solver; extracts equations from natural-language requests. */
object MathQuestionSolver {
    // Match the normalized equation, avoiding the old optional-empty groups that rejected valid inputs.
    private val equationPattern = Regex(
        """(?i)([+-]?(?:\d+(?:\.\d*)?|\.\d+)?)?x(?:\^2|²)(?:([+-](?:\d+(?:\.\d*)?|\.\d+))x)?([+-](?:\d+(?:\.\d*)?|\.\d+))?=0"""
    )

    fun solve(input: String, language: String = ""): String? {
        val source = QuestionText.extract(input).trim().replace("X", "x")
        if (!source.contains("x", true) || !source.contains("=")) return null
        val compact = source.replace(Regex("\\s+"), "").replace("²", "^2")
        val parameterMatch = Regex("""(?i)x\^2([+-]\d*\.?\d*)b([+-]\d*\.?\d*)=0""").find(compact)
        if (parameterMatch != null) {
            fun number(value: String, default: Double): Double = when (value) {
                "", "+" -> default
                "-" -> -default
                else -> value.toDoubleOrNull() ?: default
            }
            val bCoefficient = number(parameterMatch.groupValues[1], 1.0)
            val constant = number(parameterMatch.groupValues[2], 0.0)
            if (bCoefficient == 0.0) return null
            val threshold = -constant / bCoefficient
            val relation = if (bCoefficient > 0) "b ≤ ${fmt(threshold)}" else "b ≥ ${fmt(threshold)}"
            return if (language.equals("English", true)) {
                "This is a quadratic equation in x with parameter b. 1. Move the other terms: x² = -(${fmt(bCoefficient)}b + ${fmt(constant)}). 2. Take square roots: x = ±√(-(${fmt(bCoefficient)}b + ${fmt(constant)})). 3. Real roots require $relation. A numerical value for x needs a value for b."
            } else {
                "Yeh x mein quadratic equation hai aur b parameter hai.\n1. Doosri terms doosri taraf le jayein: x² = -(${fmt(bCoefficient)}b + ${fmt(constant)}).\n2. Dono taraf square root lein: x = ±√(-(${fmt(bCoefficient)}b + ${fmt(constant)})).\n3. Haqeeqi roots ke liye $relation zaroori hai.\n\nJawab: x = ±√(-(${fmt(bCoefficient)}b + ${fmt(constant)})). Numerical roots ke liye b ki value chahiye."
            }
        }

        val match = equationPattern.find(compact) ?: return null
        fun coefficient(raw: String?, default: Double): Double {
            if (raw.isNullOrBlank() || raw.trim() == "+") return default
            if (raw.trim() == "-") return -default
            return raw.replace(" ", "").toDoubleOrNull() ?: default
        }
        val a = coefficient(match.groupValues[1].ifBlank { null }, 1.0)
        val b = coefficient(match.groupValues[2].ifBlank { null }, 0.0)
        val c = coefficient(match.groupValues[3].ifBlank { null }, 0.0)
        if (a == 0.0) return null
        val d = b * b - 4.0 * a * c
        val result = when {
            d > 0.0 -> {
                val x1 = (-b + sqrt(d)) / (2.0 * a)
                val x2 = (-b - sqrt(d)) / (2.0 * a)
                "Do haqeeqi roots hain: x₁ = ${fmt(x1)} aur x₂ = ${fmt(x2)}."
            }
            d == 0.0 -> "Aik repeated haqeeqi root hai: x = ${fmt(-b / (2.0 * a))}."
            else -> "Is equation ke haqeeqi roots nahi hain; complex roots maujood hain."
        }
        val roman = !language.equals("English", true)
        return if (roman) {
            "Yeh quadratic equation hai: ax² + bx + c = 0.\n1. Coefficients: a = ${fmt(a)}, b = ${fmt(b)}, c = ${fmt(c)}.\n2. Discriminant: D = b² - 4ac = ${fmt(d)}.\n3. Quadratic formula lagayein: x = (-b ± √D) / 2a.\n4. $result\n\nJawab: $result"
        } else {
            "This is a quadratic equation: ax² + bx + c = 0.\n1. Coefficients: a = ${fmt(a)}, b = ${fmt(b)}, c = ${fmt(c)}.\n2. Discriminant: D = b² - 4ac = ${fmt(d)}.\n3. Apply the quadratic formula: x = (-b ± √D) / 2a.\n4. $result\n\nAnswer: $result"
        }
    }

    private fun fmt(value: Double): String =
        if (value.isFinite() && value == value.toLong().toDouble()) value.toLong().toString()
        else String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
}
