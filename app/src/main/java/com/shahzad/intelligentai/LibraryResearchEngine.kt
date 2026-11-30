package com.shahzad.intelligentai

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Unauthenticated public-catalog helpers. Catalog availability is checked when each request runs. */
object LibraryResearchEngine {
    private fun enc(value: String) = URLEncoder.encode(value.trim(), "UTF-8")

    private fun get(url: String): String {
        var failure: Exception? = null
        repeat(3) { attempt ->
            try {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 12_000
                    setRequestProperty("Accept", "application/json,text/plain")
                    setRequestProperty("User-Agent", "ShahzadPremium/1.0 (public educational catalog)")
                }
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) throw IllegalStateException("Public catalog HTTP $code")
                    return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } finally { connection.disconnect() }
            } catch (e: Exception) {
                failure = e
                if (attempt < 2) Thread.sleep(300L * (attempt + 1))
            }
        }
        throw IllegalStateException("Public catalog unavailable after retries: ${failure?.message ?: "network error"}")
    }

    fun run(number: Int, input: String): String {
        val q = input.trim().take(180)
        require(q.isNotBlank()) { "Book ya topic ka naam enter karein." }
        return when (number) {
            51 -> searchOpenLibrary(q)
            52 -> searchGutenberg(q)
            53 -> bookDetails(q)
            54 -> searchAuthors(q)
            55 -> searchSubject(q)
            56 -> searchPublicDomain(q)
            57 -> readPublicDomainExcerpt(q)
            58 -> citation(q)
            59 -> readingPlan(q)
            60 -> bookMetadata(q)
            else -> throw IllegalArgumentException("Unknown public library tool: $number")
        }
    }

    private fun searchOpenLibrary(query: String): String {
        val json = JSONObject(get("https://openlibrary.org/search.json?q=${enc(query)}&limit=6"))
        val docs = json.optJSONArray("docs") ?: return "No catalog results found."
        val lines = (0 until minOf(docs.length(), 6)).mapNotNull { index ->
            val item = docs.optJSONObject(index) ?: return@mapNotNull null
            val title = item.optString("title")
            if (title.isBlank()) return@mapNotNull null
            val authors = item.optJSONArray("author_name")
            val author = authors?.optString(0).orEmpty().ifBlank { "Author not listed" }
            val year = item.optInt("first_publish_year", 0).takeIf { it > 0 }?.toString() ?: "Year not listed"
            val key = item.optString("key")
            "$title — $author ($year)\nhttps://openlibrary.org$key"
        }
        return "OPEN LIBRARY SEARCH • ${json.optInt("numFound")} results\n\n" + lines.joinToString("\n\n").ifBlank { "No matching books found." } +
            "\n\nSource: https://openlibrary.org"
    }

    private fun searchGutenberg(query: String): String {
        val json = JSONObject(get("https://gutendex.com/books/?search=${enc(query)}"))
        val results = json.optJSONArray("results") ?: return "No Project Gutenberg results."
        val lines = (0 until minOf(results.length(), 6)).mapNotNull { index ->
            val item = results.optJSONObject(index) ?: return@mapNotNull null
            val title = item.optString("title")
            if (title.isBlank()) return@mapNotNull null
            val authors = item.optJSONArray("authors")
            val author = authors?.optJSONObject(0)?.optString("name").orEmpty().ifBlank { "Author not listed" }
            val formats = item.optJSONObject("formats")
            val textUrl = formats?.optString("text/plain; charset=utf-8").orEmpty()
                .ifBlank { formats?.optString("text/plain; charset=us-ascii").orEmpty() }
            "ID ${item.optInt("id")} • $title\nAuthor: $author\n" +
                (if (textUrl.startsWith("https://")) "Read text: $textUrl" else "Online text link not listed") +
                "\nDetails: https://www.gutenberg.org/ebooks/${item.optInt("id")}"
        }
        return "PROJECT GUTENBERG PUBLIC-DOMAIN CATALOG\n\n" + lines.joinToString("\n\n").ifBlank { "No matching public-domain books found." } +
            "\n\nSource: https://www.gutenberg.org"
    }

    private fun bookDetails(query: String): String {
        val json = JSONObject(get("https://openlibrary.org/search.json?title=${enc(query)}&limit=1"))
        val item = json.optJSONArray("docs")?.optJSONObject(0) ?: return "No exact book record found."
        val title = item.optString("title", query)
        val authors = item.optJSONArray("author_name")
        val subjects = item.optJSONArray("subject")
        val year = item.optInt("first_publish_year", 0).takeIf { it > 0 }?.toString() ?: "Not listed"
        val key = item.optString("key")
        return "BOOK RECORD\nTitle: $title\nAuthor(s): ${(0 until minOf(authors?.length() ?: 0, 4)).map { authors!!.optString(it) }.joinToString(", ").ifBlank { "Not listed" }}\nFirst publication: $year\nSubjects: ${(0 until minOf(subjects?.length() ?: 0, 8)).map { subjects!!.optString(it) }.joinToString(", ").ifBlank { "Not listed" }}\nCatalog: https://openlibrary.org$key\nSource: Open Library"
    }

    private fun searchAuthors(query: String): String {
        val json = JSONObject(get("https://openlibrary.org/search/authors.json?q=${enc(query)}&limit=6"))
        val docs = json.optJSONArray("docs") ?: return "No author results."
        val lines = (0 until minOf(docs.length(), 6)).mapNotNull { i ->
            val item = docs.optJSONObject(i) ?: return@mapNotNull null
            val name = item.optString("name")
            if (name.isBlank()) return@mapNotNull null
            "$name • ${item.optInt("work_count")} catalogued works\nhttps://openlibrary.org${item.optString("key")}"
        }
        return "AUTHOR SEARCH\n\n" + lines.joinToString("\n\n").ifBlank { "No matching authors." } + "\n\nSource: Open Library"
    }

    private fun searchSubject(query: String): String {
        val subject = query.lowercase().replace(Regex("[^a-z0-9 -]"), "").replace(" ", "_")
        val json = JSONObject(get("https://openlibrary.org/subjects/${enc(subject)}.json?limit=8"))
        val works = json.optJSONArray("works") ?: return "No subject records found."
        val lines = (0 until minOf(works.length(), 8)).mapNotNull { i ->
            val item = works.optJSONObject(i) ?: return@mapNotNull null
            val title = item.optString("title")
            if (title.isBlank()) return@mapNotNull null
            "$title\nhttps://openlibrary.org${item.optString("key")}"
        }
        return "SUBJECT: $query\n\n" + lines.joinToString("\n\n").ifBlank { "No books listed for this subject." } + "\n\nSource: Open Library"
    }

    private fun searchPublicDomain(query: String): String = searchGutenberg(query)

    private fun readPublicDomainExcerpt(query: String): String {
        val json = JSONObject(get("https://gutendex.com/books/?search=${enc(query)}"))
        val item = json.optJSONArray("results")?.optJSONObject(0)
            ?: return "No public-domain text match found. Try a shorter title or author name."
        val title = item.optString("title")
        val id = item.optInt("id")
        val formats = item.optJSONObject("formats")
        val address = formats?.optString("text/plain; charset=utf-8").orEmpty()
            .ifBlank { formats?.optString("text/plain; charset=us-ascii").orEmpty() }
        if (!address.startsWith("https://")) return "A catalogue record exists for $title, but a plain-text reading file is not listed.\nhttps://www.gutenberg.org/ebooks/$id"
        val text = get(address).replace(Regex("(?is)^.*?\\*\\*\\* START OF (THE|THIS) PROJECT GUTENBERG EBOOK.*?\\*\\*\\*"), "")
            .replace(Regex("(?is)\\*\\*\\* END OF (THE|THIS) PROJECT GUTENBERG EBOOK.*$"), "").trim()
        return "PUBLIC-DOMAIN READING PREVIEW\n$title\n\n" + text.take(4500) +
            if (text.length > 4500) "\n\n[Preview limited to 4,500 characters. Continue reading at https://www.gutenberg.org/ebooks/$id]" else "\n\nFull text: https://www.gutenberg.org/ebooks/$id"
    }

    private fun citation(query: String): String {
        val json = JSONObject(get("https://openlibrary.org/search.json?title=${enc(query)}&limit=1"))
        val item = json.optJSONArray("docs")?.optJSONObject(0) ?: return "Book record not found; cannot create a verified citation."
        val authors = item.optJSONArray("author_name")
        val author = authors?.optString(0).orEmpty().ifBlank { "Author unknown" }
        val title = item.optString("title", query)
        val year = item.optInt("first_publish_year", 0).takeIf { it > 0 }?.toString() ?: "n.d."
        val url = "https://openlibrary.org${item.optString("key")}"
        return "DRAFT APA-STYLE BOOK REFERENCE\n$author. ($year). *$title*. Open Library. $url\n\nVerify the edition, publisher and publication year before using this as a final academic citation."
    }

    private fun readingPlan(query: String): String =
        "READING PLAN • $query\n\n1. Preview the title, author and table of contents.\n2. Read a manageable section and note its main idea.\n3. Write a short summary in your own words.\n4. Record unfamiliar terms and check them in a reliable reference.\n5. Review your notes and list two questions for further study.\n\nThis is a general study plan, not a claim that a particular book has been opened."

    private fun bookMetadata(query: String): String = bookDetails(query)
}
