package com.shahzad.intelligentai

import java.util.Locale

/** Small RFC 9309-oriented robots policy evaluator with group and longest-match handling. */
internal object PublicRobotsPolicy {
    private data class Rule(val allow: Boolean, val path: String)
    private data class Group(val agents: List<String>, val rules: List<Rule>)

    fun allows(robotsText: String, requestPath: String, userAgent: String = "ShahzadPremiumResearchBot"): Boolean {
        val groups = parse(robotsText)
        val agent = userAgent.lowercase(Locale.ROOT)
        val matching = groups.filter { group -> group.agents.any { it == "*" || agent.contains(it) } }
        if (matching.isEmpty()) return true
        val specific = matching.filter { group -> group.agents.any { it != "*" && agent.contains(it) } }
        val selected = if (specific.isNotEmpty()) specific else matching.filter { group -> group.agents.contains("*") }
        val rules = selected.flatMap { it.rules }.filter { it.path.isNotEmpty() && matches(it.path, requestPath) }
        if (rules.isEmpty()) return true
        val bestLength = rules.maxOf { specificity(it.path) }
        return rules.filter { specificity(it.path) == bestLength }.any { it.allow }
    }

    private fun parse(text: String): List<Group> {
        val groups = mutableListOf<Group>()
        var agents = mutableListOf<String>()
        var rules = mutableListOf<Rule>()
        var hasRules = false
        fun finish() {
            if (agents.isNotEmpty()) groups += Group(agents.toList(), rules.toList())
            agents = mutableListOf()
            rules = mutableListOf()
            hasRules = false
        }
        text.lineSequence().forEach { raw ->
            val line = raw.substringBefore("#").trim()
            val colon = line.indexOf(':')
            if (line.isBlank() || colon <= 0) return@forEach
            val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = line.substring(colon + 1).trim()
            when (key) {
                "user-agent" -> {
                    if (hasRules) finish()
                    if (value.isNotBlank()) agents += value.lowercase(Locale.ROOT)
                }
                "allow", "disallow" -> {
                    if (agents.isNotEmpty()) {
                        hasRules = true
                        if (value.isNotEmpty()) rules += Rule(key == "allow", value)
                    }
                }
            }
        }
        finish()
        return groups
    }

    private fun matches(pattern: String, path: String): Boolean {
        // RFC 9309: percent-encoded unreserved octets are decoded before comparison;
        // reserved octets stay encoded, with hexadecimal digits normalized.
        val normalizedPattern = normalizePercentEncoding(pattern)
        val normalizedPath = normalizePercentEncoding(path)
        val anchored = normalizedPattern.endsWith("$")
        val body = if (anchored) normalizedPattern.dropLast(1) else normalizedPattern
        val regex = body.split("*").joinToString(".*") { Regex.escape(it) }
        return Regex("^$regex" + if (anchored) "$" else ".*$").matches(normalizedPath)
    }

    private fun normalizePercentEncoding(value: String): String =
        Regex("%([0-9a-fA-F]{2})").replace(value) { match ->
            val octet = match.groupValues[1].toInt(16)
            val character = octet.toChar()
            if (character in 'a'..'z' || character in 'A'..'Z' ||
                character in '0'..'9' || character in setOf('-', '.', '_', '~')) {
                character.toString()
            } else {
                "%%%02X".format(Locale.ROOT, octet)
            }
        }

    private fun specificity(path: String): Int = path.count { it != '*' && it.code != 36 }
}
 }
}
