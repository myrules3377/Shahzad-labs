package com.shahzad.intelligentai

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Public unauthenticated research; API keys and Vault secrets are never sent here. */
object PublicWebClient {
    fun answer(prompt: String): String {
        val marker = "User input:"
        val markerIndex = prompt.lastIndexOf(marker)
        val rawInput = (if (markerIndex >= 0) prompt.substring(markerIndex + marker.length) else prompt).trim()
        val query = publicQuery(rawInput)
            ?: throw IllegalStateException("Public web fallback skipped: this request may contain private or non-public text, so user-supplied content was not sent to a search service.")

        val wiki = runCatching { wikipediaResults(query) }.getOrNull().orEmpty()
        if (wiki.isNotEmpty()) return buildString {
            append("AI is unavailable or inactive. This answer uses public web information only.\n\n")
            append("Answer based on public sources:\n")
            wiki.forEachIndexed { index, item ->
                append("\n${index + 1}. ${item.first}\n${item.second}\nSource: ${item.third}\n")
            }
            append("\nNote: Public-source summaries may be incomplete. Verify important facts with the linked source.")
        }

        val instant = runCatching { duckDuckGoResult(query) }.getOrNull()
        if (!instant.isNullOrBlank()) return "AI is unavailable or inactive. Public web result:\n\n$instant"
        throw IllegalStateException("AI unavailable and no usable public web source could be reached. Check your internet connection and try again.")
    }

    private fun publicQuery(raw: String): String? {
        if (raw.isBlank() || raw.length > 140 || raw.contains('\n')) return null
        val privatePattern = Regex("(?i)\\b(my|i am|i'm|my name|email|password|token|secret|api key|address|phone|pin|account|private|confidential)\\b")
        if (privatePattern.containsMatchIn(raw) || Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE).containsMatchIn(raw)) return null
        val isQuestion = raw.contains("?") || Regex("(?i)^(what|who|when|where|why|how|define|explain|tell me about|information about|essay on|write an essay on)\\b").containsMatchIn(raw)
        val isShortTopic = raw.split(Regex("\\s+")).size <= 4
        if (!isQuestion && !isShortTopic) return null
        return raw.replace(Regex("(?i)^(what is|who is|define|explain|tell me about|information about)\\s+"), "").trim().takeIf { it.isNotBlank() }
    }

    private fun wikipediaResults(query: String): List<Triple<String, String, String>> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val endpoint = "https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$encoded&gsrlimit=3&prop=extracts&exintro=1&explaintext=1&format=json&origin=*"
        val root = JSONObject(get(endpoint))
        val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val found = mutableListOf<Pair<Int, Triple<String, String, String>>>()
        val keys = pages.keys()
        while (keys.hasNext()) {
            val page = pages.optJSONObject(keys.next()) ?: continue
            val extract = page.optString("extract").trim()
            if (extract.isBlank()) continue
            val title = page.optString("title", "Public reference")
            val pageId = page.optLong("pageid")
            found.add(page.optInt("index", 999) to Triple(title, extract.take(900), "https://en.wikipedia.org/?curid=$pageId"))
        }
        return found.sortedBy { it.first }.map { it.second }
    }

    private fun duckDuckGoResult(query: String): String? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val root = JSONObject(get("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"))
        val abstractText = root.optString("AbstractText").trim()
        val abstractUrl = root.optString("AbstractURL").trim()
        if (abstractText.isNotBlank() && abstractUrl.startsWith("https://")) return "$abstractText\nSource: $abstractUrl"
        val related = root.optJSONArray("RelatedTopics") ?: return null
        for (i in 0 until related.length()) {
            val item = related.optJSONObject(i) ?: continue
            val text = item.optString("Text").trim()
            val url = item.optString("FirstURL").trim()
            if (text.isNotBlank() && url.startsWith("https://")) return "$text\nSource: $url"
        }
        return null
    }

    private fun get(address: String): String {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 18_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ShahzadPremiumAndroid/1.0 (public research)")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("Public source returned HTTP $code.")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { connection.disconnect() }
    }
}
