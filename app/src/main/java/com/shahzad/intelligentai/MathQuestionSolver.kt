package com.shahzad.intelligentai

import java.util.Locale
import kotlin.math.sqrt

/** Deterministic helper for common school-level quadratic equations. */
object MathQuestionSolver {
    private val equationPattern = Regex(
        """(?i)^\s*([+-]?\s*\d*\.?\d*)?\s*x\s*(?:\^\s*2|²)\s*([+-]\s*\d*\.?\d*)?\s*x?\s*([+-]\s*\d*\.?\d*)?\s*=\s*0\s*$"""
    )

    fun solve(input: String, language: String = ""): String? {
        val q = input.substringAfterLast("User input:", input).trim()
            .replace("X", "x").replace("²", "^2").replace(Regex("\\s+"), "")
        if (!q.contains("x", true) || !q.contains("=")) return null
        val match = equationPattern.matchEntire(q) ?: return null
        fun coefficient(raw: String?, default: Double): Double {
            if (raw.isNullOrBlank() || raw == "+") return default
            if (raw == "-") return -default
            return raw.replace(" ", "").toDoubleOrNull() ?: default
        }
        val a = coefficient(match.groupValues[1].ifBlank { null }, 1.0)
        val b = coefficient(match.groupValues[2].ifBlank { null }, 0.0)
        val c = coefficient(match.groupValues[3].ifBlank { null }, 0.0)
        if (a == 0.0) return null
        val d = b * b - 4.0 * a * c
        val result = when {
            d > 0 -> {
                val x1 = (-b + sqrt(d)) / (2.0 * a)
                val x2 = (-b - sqrt(d)) / (2.0 * a)
                "Discriminant D = b² - 4ac = $d. Do alag haqeeqi roots hain: x₁ = \${fmt(x1)} aur x₂ = \${fmt(x2)}."
            }
            d == 0.0 -> "Discriminant D = 0. Is equation ka aik repeated haqeeqi root hai: x = \${fmt(-b / (2.0 * a))}."
            else -> "Discriminant D = $d. Is equation ke haqeeqi (real) roots nahi hain; complex roots maujood hain."
        }
        val roman = language.equals("Roman Urdu", true) || language.isBlank()
        return if (roman) {
            "Yeh quadratic equation hai: ax² + bx + c = 0.\n1. a = \${fmt(a)}, b = \${fmt(b)}, c = \${fmt(c)}.\n2. Discriminant nikaalein: D = b² - 4ac = $d.\n3. $result\n4. Formula x = (-b ± √D) / 2a se roots milte hain.\n\nJawab: $result"
        } else {
            "This is a quadratic equation in standard form ax² + bx + c = 0.\n1. a = \${fmt(a)}, b = \${fmt(b)}, c = \${fmt(c)}.\n2. Discriminant: D = b² - 4ac = $d.\n3. $result\n4. Use x = (-b ± √D) / 2a.\n\nAnswer: $result"
        }
    }

    private fun fmt(value: Double): String =
        if (value.isFinite() && value == value.toLong().toDouble()) value.toLong().toString()
        else String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
}
