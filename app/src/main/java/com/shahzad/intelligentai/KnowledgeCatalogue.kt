package com.shahzad.intelligentai
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Live public catalogue index, paginates up to 1,500 Open Library records per search. */
object KnowledgeCatalogue {
    const val MAX_INDEX_RECORDS = 1500
    val categories = listOf(
        "Formal & Informal Logic", "Deductive & Inductive Reasoning", "Critical Thinking & Argumentation",
        "Question Refinement & Analytical Writing", "Human Psychology & Decision-Making",
        "Cognitive Biases & Social Psychology", "Persuasion Literacy & Manipulation Awareness",
        "Information Structuring: What / Why / How", "Research Methods & Source Evaluation",
        "Language, Translation & Communication"
    )
    data class Record(val title: String, val author: String, val year: String, val category: String, val url: String)
    fun search(query: String, maxRecords: Int = MAX_INDEX_RECORDS): String {
        require(query.isNotBlank()) { "Book ya research topic enter karein." }
        val limit = maxRecords.coerceIn(1, MAX_INDEX_RECORDS)
        val records = mutableListOf<Record>()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val perPage = 100
        val pages = (limit + perPage - 1) / perPage
        for (page in 1..pages) {
            val json = JSONObject(get("https://openlibrary.org/search.json?q=$encoded&page=$page&limit=$perPage"))
            val docs = json.optJSONArray("docs") ?: break
            if (docs.length() == 0) break
            for (i in 0 until docs.length()) {
                val item = docs.optJSONObject(i) ?: continue
                val title = item.optString("title").trim()
                if (title.isBlank()) continue
                val subjects = item.optJSONArray("subject")
                val subjectText = (0 until minOf(subjects?.length() ?: 0, 8)).joinToString(" ") { subjects!!.optString(it) }
                val category = classify(query + " " + subjectText)
                val author = item.optJSONArray("author_name")?.optString(0).orEmpty().ifBlank { "Author not listed" }
                val year = item.optInt("first_publish_year", 0).takeIf { it > 0 }?.toString() ?: "Year not listed"
                records.add(Record(title, author, year, category, "https://openlibrary.org" + item.optString("key")))
                if (records.size >= limit) break
            }
            if (records.size >= limit || docs.length() < perPage) break
        }
        if (records.isEmpty()) return "No public catalogue records found. Try a broader topic."
        val listing = records.mapIndexed { i, r -> "\${i + 1}. \${r.title} — \${r.author} (\${r.year})\\nCategory: \${r.category}\\n\${r.url}" }
        return "PUBLIC KNOWLEDGE CATALOGUE • \${records.size} records\\nCapacity: up to $MAX_INDEX_RECORDS live public records per search\\n\\n" +
            listing.joinToString("\\n\\n") + "\\n\\nSource: Open Library. Catalogue records do not guarantee free full-text access."
    }
    fun classify(text: String): String {
        val s = text.lowercase()
        return when {
            listOf("psychology", "bias", "decision", "persuasion", "behavior").any(s::contains) -> "Human Psychology & Decision-Making"
            listOf("logic", "deductive", "inductive", "argument", "reason").any(s::contains) -> "Logic & Reasoning"
            listOf("question", "analytical", "critical thinking").any(s::contains) -> "Question Refinement & Critical Thinking"
            listOf("what", "why", "how", "structure", "organize").any(s::contains) -> "Information Structuring: What / Why / How"
            listOf("research", "source", "evidence").any(s::contains) -> "Research & Source Evaluation"
            else -> "General Books & Learning"
        }
    }
    private fun get(address: String): String {
        val c = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 8_000; readTimeout = 12_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ShahzadPremium/1.0 public catalogue")
        }
        return try {
            val status = c.responseCode
            if (status !in 200..299) throw IllegalStateException("Open Library HTTP $status")
            c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { c.disconnect() }
    }
}