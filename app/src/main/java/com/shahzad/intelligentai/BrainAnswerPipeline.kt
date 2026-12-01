package com.shahzad.intelligentai

import java.util.Locale

/**
 * Offline-first coordinator used only after every configured AI model fails.
 * It performs a question-first lookup, gathers independent public sources,
 * checks relevance, synthesizes the main points and cleans the final answer.
 * It never claims that an unavailable source was checked.
 */
object BrainAnswerPipeline {
    private data class Source(val title: String, val text: String, val url: String)

    fun answer(rawPrompt: String, responseLanguage: String = ""): String {
        val question = QuestionText.extract(rawPrompt).trim()
        if (question.isBlank()) return unavailable(responseLanguage)

        // If the configured model failed after context gathering, preserve and format the gathered
        // Upload Box and public-web excerpts instead of discarding them or inventing replacement facts.
        val uploadedMaterial = extractSection(
            rawPrompt,
            "UPLOAD BOX — RELEVANT USER-PROVIDED MATERIAL:",
            "PUBLIC WEB RESEARCH —"
        )
        val gatheredWebMaterial = extractSection(
            rawPrompt,
            "PUBLIC WEB RESEARCH — UNVERIFIED SOURCE EXCERPTS:",
            "STRICT PRESENTATION RULES:"
        )
        if (uploadedMaterial.isNotBlank() || gatheredWebMaterial.isNotBlank()) {
            val grounded = buildString {
                append("Gathered reference material for: ")
                append(question.take(220))
                if (uploadedMaterial.isNotBlank()) {
                    append("\n\nUploaded knowledge:\n")
                    append(uploadedMaterial)
                }
                if (gatheredWebMaterial.isNotBlank()) {
                    append("\n\nPublic web research excerpts:\n")
                    append(gatheredWebMaterial)
                }
                append("\n\nNote: This is a structured presentation of collected excerpts, not an independently verified conclusion.")
            }
            return localize(grounded, responseLanguage)
        }

        // Brain stage 1: identify the user's real subject and avoid leaking private inputs.
        val query = InternetAssistant.cleanQuery(question).take(200)
        if (query.isBlank()) return offlineOrUnavailable(question, responseLanguage)
        if (!PublicWebClient.canSearchPublicly(question)) {
            return offlineOrUnavailable(question, responseLanguage)
        }

        // Brain stage 2-3: collect two independent public-source candidates.
        val candidates = listOfNotNull(
            runCatching { InternetAssistant.getWikipediaSummary(query) }.getOrNull()?.let(::parseSource),
            runCatching { InternetAssistant.quickFacts(query) }.getOrNull()?.let(::parseSource)
        ).distinctBy { it.url.ifBlank { it.title.lowercase(Locale.ROOT) } }

        // Brain stage 4: reject clearly unrelated results and extract only supported facts.
        val relevant = candidates.filter { isRelevant(query, it) }
        if (relevant.isEmpty()) return offlineOrUnavailable(question, responseLanguage)

        val primary = relevant.first()
        val sentences = primary.text
            .split(Regex("(?<=[.!?])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.length > 18 && !it.startsWith("Source:", true) }
            .distinct()
            .take(5)

        // Brain stage 5: produce a concise answer with traceable sources, not raw search output.
        val answer = buildString {
            append(primary.title.ifBlank { query })
            append("\n")
            append(sentences.joinToString(" "))
            if (sentences.isEmpty()) append(primary.text.take(900))
            if (relevant.size > 1) {
                append("\n\nAdditional source: ")
                append(relevant[1].title.ifBlank { relevant[1].url })
                if (relevant[1].url.isNotBlank()) append(" — ").append(relevant[1].url)
            }
            if (primary.url.isNotBlank()) append("\n\nSource: ").append(primary.url)
            append("\n\nNote: Yeh jawab available public-source information par mabni hai; source ki date aur context ko zaroor check karein.")
        }.trim()

        return localize(answer, responseLanguage)
    }

    private fun extractSection(raw: String, startMarker: String, endMarker: String): String {
        val start = raw.indexOf(startMarker, ignoreCase = true)
        if (start < 0) return ""
        val contentStart = start + startMarker.length
        val endCandidates = listOf(endMarker, "STRICT PRESENTATION RULES:")
            .distinct()
            .map { raw.indexOf(it, contentStart, ignoreCase = true) }
            .filter { it >= 0 }
        val end = endCandidates.minOrNull() ?: raw.length
        return raw.substring(contentStart, end).trim()
    }

    private fun parseSource(raw: String): Source? {
        val lines = raw.trim().lines()
        val contentLines = lines.filterNot { it.trim().startsWith("Source:", true) }
        val sourceLine = lines.lastOrNull { it.trim().startsWith("Source:", true) }.orEmpty()
        val url = sourceLine.substringAfter(":", "").trim()
        val hasHeading = contentLines.size >= 2
        val title = if (hasHeading) contentLines.first().trim() else "Public web result"
        val text = contentLines.drop(if (hasHeading) 1 else 0).joinToString(" ").trim()
        if (text.isBlank()) return null
        return Source(title, text, url)
    }

    private fun isRelevant(query: String, source: Source): Boolean {
        val stop = setOf("what", "when", "where", "which", "who", "why", "how", "does", "mean", "meant", "about", "explain", "define", "please", "tell", "give", "with", "from", "into", "that", "this", "the", "and", "for")
        val terms = Regex("[a-z0-9]{3,}").findAll(query.lowercase(Locale.ROOT))
            .map { it.value }.filterNot { it in stop }.toSet()
        if (terms.isEmpty()) return true
        val haystack = (source.title + " " + source.text.take(1600)).lowercase(Locale.ROOT)
        val matched = terms.count { haystack.contains(it) }
        return matched >= if (terms.size <= 2) terms.size else (terms.size + 1) / 2
    }

    private fun offlineOrUnavailable(question: String, language: String): String {
        val local = OfflineKnowledgeBase.answer(question)
        if (local != null) return localize(local, language)
        val safeTopic = question.replace(Regex("\\s+"), " ").take(180)
        return if (language.equals("English", true)) {
            "I understood your question about: $safeTopic. I could not retrieve a relevant public source, so I will not invent facts. The useful next step is to check an official or primary source for this exact topic."
        } else {
            "Aapka sawal samajh aa gaya: $safeTopic. Relevant online source available nahi mila, is liye main ghair-tasdeeq-shuda facts nahi banaunga. Is topic ka sahi jawab official ya primary source se verify karna zaroori hai."
        }
    }

    private fun unavailable(language: String) =
        if (language.equals("English", true)) "Please enter a complete question so I can identify its topic."
        else "Meherbani karke mukammal sawal likhein taa-ke uska topic samajh sakoon."

    private fun localize(text: String, language: String): String {
        if (language.isBlank() || language.equals("English", true)) return text
        return runCatching { LanguageToolEngine.verifyAndRewrite(text, language) }.getOrDefault(text)
    }
}

/** Small, stable offline knowledge set. Unknown topics are never fabricated. */
private object OfflineKnowledgeBase {
    private val entries = listOf(
        Triple(listOf("ziauddin university", "ziauddin"), "Ziauddin University", "Ziauddin University Pakistan ki HEC-recognized, not-for-profit higher-education institution hai. Iska main campus Clifton, Karachi mein hai aur yeh medicine, health sciences, pharmacy, engineering, computing, nursing, law aur doosre academic fields mein programs offer karti hai. University ka Sukkur campus bhi hai. Current programs aur admissions ki details official university website par check karein."),
        Triple(listOf("artificial intelligence", "what is ai", "ai meaning"), "Artificial Intelligence (AI)", "AI computer science ka field hai jisme computer systems ko aise tasks karne ke liye banaya jata hai jin mein aam tor par human intelligence ki zaroorat hoti hai, jaise language samajhna, patterns pehchanna aur problems solve karna."),
        Triple(listOf("internet", "what is internet"), "Internet", "Internet duniya bhar ke connected computer networks ka nizaam hai. Is ke zariye devices information exchange karte, websites access karte aur online services use karte hain."),
        Triple(listOf("computer", "what is computer"), "Computer", "Computer ek electronic device hai jo input leta, instructions ke mutabiq data process karta, information store karta aur output deta hai."),
        Triple(listOf("university", "what is university"), "University", "University higher-education institution hoti hai jahan students undergraduate ya postgraduate degrees ke liye parhte aur research karte hain."),
        Triple(listOf("ethical hacking", "what is ethical hacking"), "Ethical Hacking", "Ethical hacking mein authorized permission ke saath computer systems ki security test ki jati hai taa-ke weaknesses ko identify karke owners ko unhein fix karne mein madad di ja sake."),
        Triple(listOf("algorithm", "what is algorithm"), "Algorithm", "Algorithm kisi problem ko solve karne ya task complete karne ke liye clear, ordered instructions ka set hota hai."),
        Triple(listOf("photosynthesis", "what is photosynthesis"), "Photosynthesis", "Photosynthesis woh process hai jisme green plants sunlight ki energy use karke carbon dioxide aur water se glucose banate hain aur oxygen release karte hain."),
        Triple(listOf("gravity", "what is gravity"), "Gravity", "Gravity mass wali cheezon ke darmiyan attraction hai. Earth ki gravity objects ko apne centre ki taraf kheenchti hai aur humein zameen par rakhti hai."),
        Triple(listOf("programming", "what is programming"), "Programming", "Programming computer ko instructions likhne ka process hai. Programmer kisi programming language mein code likhta hai taa-ke computer required task perform kar sake.")
    )

    fun answer(question: String): String? {
        val q = question.lowercase(Locale.ROOT)
        val entry = entries.firstOrNull { (keys, _, _) -> keys.any { key -> if (key == "ai") Regex("(?i)\\bai\\b").containsMatchIn(q) else q.contains(key) } } ?: return null
        return entry.second + "\n" + entry.third + "\n\nYeh bunyadi offline explanation hai; specific ya current details ke liye authoritative source check karein."
    }
}
