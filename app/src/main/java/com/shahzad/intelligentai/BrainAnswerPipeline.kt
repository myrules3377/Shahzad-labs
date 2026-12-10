package com.shahzad.intelligentai

import java.util.Locale

/**
 * Live-web-first coordinator used only after every configured AI model fails.
 * It requires retrieved public-web evidence and never substitutes the offline knowledge base,
 * checks relevance, synthesizes the main points and cleans the final answer.
 * It never claims that an unavailable source was checked.
 */
object BrainAnswerPipeline {
    private data class Source(val title: String, val text: String, val url: String)

    fun answer(rawPrompt: String, responseLanguage: String = ""): String {
        val question = QuestionText.extract(rawPrompt).trim()
        if (question.isBlank()) return unavailable(responseLanguage)

        // Brain stage 1: identify the user's real subject and avoid leaking private inputs.
        val query = InternetAssistant.cleanQuery(question).take(200)
        if (query.isBlank()) return offlineOrUnavailable(question, responseLanguage)
        if (!PublicWebClient.canSearchPublicly(question)) {
            // Sensitive input must never be sent to public search. Internet mode has
            // no offline knowledge fallback, so report that live research was blocked.
            return privacyBlocked(responseLanguage)
        }

        // Brain stage 2-3: collect two independent public-source candidates.
        val candidates = PublicHtmlSearch.search(query, maxResults = AdvancedResearchPolicy.NORMAL_MAX_SOURCES).map { page ->
            Source(
                title = page.title,
                text = listOf(page.snippet, page.extract).filter { it.isNotBlank() }.joinToString(" "),
                url = page.url
            )
        }.distinctBy { it.url }

        // Reject unrelated pages and only summarize facts present in the retrieved sources.
        val relevant = candidates.filter { isRelevant(query, it) }
        if (relevant.isEmpty()) return offlineOrUnavailable(question, responseLanguage)

        val answer = buildString {
            append(relevant.first().title.ifBlank { query })
            relevant.take(AdvancedResearchPolicy.NORMAL_MAX_SOURCES).forEachIndexed { index, source ->
                val sentences = source.text
                    .split(Regex("(?<=[.!?])\\s+|\n+"))
                    .map { it.trim() }
                    .filter { it.length > 18 && !it.startsWith("Source:", true) }
                    .distinct()
                    .take(if (index == 0) 5 else 3)
                append(if (index == 0) "\n" else "\n\nCross-check: ")
                if (index > 0) append(source.title.ifBlank { source.url }).append(" — ")
                append(sentences.joinToString(" ").ifBlank { source.text.take(700) })
            }
            append("\n\nSources checked:")
            relevant.take(AdvancedResearchPolicy.NORMAL_MAX_SOURCES).forEach { source ->
                if (source.url.isNotBlank()) append("\n- ").append(source.title).append(": ").append(source.url)
            }
            append("\n\nNote: Yeh jawab available public HTML sources par mabni hai; source ki date aur context ko zaroor check karein.")
        }.trim()

        return localize(answer, responseLanguage)
    }

    /** Legacy compatibility entry point: offline factual answering is intentionally disabled. */
    fun answerOffline(rawPrompt: String, responseLanguage: String = ""): String {
        val question = QuestionText.extract(rawPrompt).trim()
        if (question.isBlank()) return unavailable(responseLanguage)
        return offlineOrUnavailable(question, responseLanguage)
    }

    /** Summarize evidence already retrieved by HybridResearchEngine without calling an AI provider. */
    fun answerFromSources(
        rawPrompt: String,
        sources: List<ResearchSource>,
        responseLanguage: String = ""
    ): String {
        val question = QuestionText.extract(rawPrompt).trim()
        if (question.isBlank()) return unavailable(responseLanguage)
        val query = InternetAssistant.cleanQuery(question).take(200)
        if (query.isBlank()) return offlineOrUnavailable(question, responseLanguage)
        val candidates = sources.map { source ->
            Source(source.title, source.excerpt, source.location)
        }.distinctBy { it.url }
        val relevant = candidates.filter { isRelevant(query, it) }
        if (relevant.isEmpty()) return offlineOrUnavailable(question, responseLanguage)
        val answer = buildString {
            append(relevant.first().title.ifBlank { query })
            relevant.take(AdvancedResearchPolicy.NORMAL_MAX_SOURCES).forEachIndexed { index, source ->
                val sentences = source.text
                    .split(Regex("(?<=[.!?])\\s+|\n+"))
                    .map { it.trim() }
                    .filter { it.length > 18 && !it.startsWith("Source:", true) }
                    .distinct()
                    .take(if (index == 0) 4 else 2)
                append(if (index == 0) "\n" else "\n\nCross-check: ")
                if (index > 0) append(source.title.ifBlank { source.url }).append(" — ")
                append(sentences.joinToString(" ").ifBlank { source.text.take(700) })
            }
            append("\n\nSources checked:")
            relevant.take(AdvancedResearchPolicy.NORMAL_MAX_SOURCES).forEach { source ->
                if (source.url.isNotBlank()) append("\n- ").append(source.title).append(": ").append(source.url)
            }
            append("\n\nNote: Yeh jawab retrieved public sources par mabni hai; source ki date aur context ko check karein.")
        }.trim()
        return localize(answer, responseLanguage)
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
        val stop = setOf("what", "when", "where", "which", "who", "why", "how", "does", "mean", "meant", "about", "explain", "define", "please", "tell", "give", "with", "from", "into", "that", "this", "the", "and", "for", "kya", "kaise", "kahan", "kyun", "batao", "samjhao", "hai", "hain", "aur", "mein", "ka", "ki", "ke")
        val terms = Regex("[a-z0-9]{3,}").findAll(query.lowercase(Locale.ROOT))
            .map { it.value }.filterNot { it in stop }.toSet()
        if (terms.isEmpty()) return true
        val haystack = (source.title + " " + source.text.take(1600)).lowercase(Locale.ROOT)
        val matched = terms.count { haystack.contains(it) }
        val required = if (terms.size <= 2) 1 else (terms.size + 1) / 2
        return matched >= required
    }

    private fun privacyBlocked(language: String): String =
        if (language.equals("English", true)) {
            "For privacy, public website research was not attempted because the message may contain sensitive information. Remove passwords, API keys, and personal identifiers, then try again."
        } else {
            "Privacy ki wajah se public website research nahi ki gayi kyun ke message mein sensitive maloomat ho sakti hai. Passwords, API keys aur personal identifiers hata kar dobara try karein."
        }

    private fun offlineOrUnavailable(question: String, language: String): String =
        if (language.equals("English", true)) {
            "I could not retrieve a relevant live website source. I will not use offline knowledge as a substitute or invent facts. Please retry when public websites are reachable."
        } else {
            "Live website se relevant maloomat retrieve nahi hui. Main offline knowledge ko website ka badal bana kar jawab nahi dunga. Public websites available hon to dobara try karein."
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
        Triple(listOf("police", "police officer", "police department", "police ka kaam", "police kya karti hai", "what is police"), "Police", "Police aik public law-enforcement service hoti hai jo qanoon par amal karwane, aman-o-aman barqarar rakhne, emergencies mein madad dene aur logon ki hifazat mein kirdar ada karti hai. Police ka ikhtiyar mulk ke qanoon aur legal procedures ke mutabiq hota hai.\n\nYeh general explanation hai; kisi specific mulk ke police powers aur complaint process ke liye us mulk ke official rules check karein."),
        Triple(listOf("government", "what is government", "government meaning", "government ka matlab", "hukumat", "what is a government"), "Government", "Government ya hukumat woh idaraati nizaam hai jo kisi mulk, province ya ilaqay ko chalata hai. Is ke bunyadi kaamon mein qawaneen banana aur un par amal karwana, public services dena, aman-o-aman aur public administration sambhalna, aur public resources ka intizam shamil hota hai. Government ki structure parliamentary, presidential ya doosri constitutional shaklon mein ho sakti hai. Yeh general definition hai; kisi specific mulk ke current officials aur powers ke liye official government sources verify karein."),
        Triple(listOf("programming", "what is programming"), "Programming", "Programming computer ko instructions likhne ka process hai. Programmer kisi programming language mein code likhta hai taa-ke computer required task perform kar sake.")
    )

    fun answer(question: String): String? {
        val q = normalizeTopic(question)
        val entry = entries.firstOrNull { (keys, _, _) ->
            keys.any { key -> normalizeTopic(key) == q }
        } ?: return null
        return entry.second + "\n" + entry.third + "\n\nYeh bunyadi offline explanation hai; specific ya current details ke liye authoritative source check karein."
    }

    // Match the whole requested topic, not a word buried inside an unrelated question.
    private fun normalizeTopic(value: String): String {
        var normalized = value.lowercase(Locale.ROOT)
            // Normalize common Urdu-script question words before punctuation cleanup.
            .replace("پولیس", " police ").replace("کیا", " kya ")
            .replace("ہے", " hai ").replace("ہیں", " hain ")
            .replace("ہوتی", " hoti ").replace("ہوتا", " hota ")
            .replace("کا", " ka ").replace("کام", " kaam ")
            .replace("بتائیں", " batao ").replace("بتاؤ", " batao ")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .replace(Regex("\\s+(?:my\\s+)?(?:api\\s*key|password|secret|token)\\s+is\\s+.*$"), "")
            .trim()
        val prefixes = listOf(
            "what is ", "what are ", "who is ", "who are ",
            "explain ", "define ", "tell me about ", "meaning of ",
            "mujhe batao ", "please tell me about ", "kya hai "
        )
        prefixes.firstOrNull { normalized.startsWith(it) }?.let {
            normalized = normalized.removePrefix(it).trim()
        }
        val questionSuffixes = listOf(
            " kya hoti hai", " kya hota hai", " kya hai",
            " ka matlab kya hai", " ke bare mein batao", " ke baare mein batao",
            " kya karti hai", " kya karta hai"
        )
        questionSuffixes.firstOrNull { normalized.endsWith(it) }?.let {
            normalized = normalized.removeSuffix(it).trim()
        }
        normalized = normalized.removePrefix("a ").removePrefix("an ").removePrefix("the ").trim()
        return normalized
    }
}
