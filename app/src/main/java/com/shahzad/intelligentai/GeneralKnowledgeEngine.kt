package com.shahzad.intelligentai

import java.util.Locale

/**
 * Fast deterministic conversation and stable general-knowledge layer.
 * Runs locally before public research; it does not consume an AI provider quota.
 */
object GeneralKnowledgeEngine {
    private data class Fact(val keys: Set<String>, val title: String, val romanUrdu: String, val english: String)

    private val facts = listOf(
        Fact(
            setOf("pakistan", "what is pakistan", "tell me about pakistan"),
            "Pakistan",
            "Pakistan South Asia ka aik mulk hai. Is ka dar-ul-hukoomat Islamabad hai. Pakistan 14 August 1947 ko azad hua aur iska rasmi naam Islamic Republic of Pakistan hai. Urdu qaumi zaban hai, jabke English hukoomat aur idaron mein bhi istemal hoti hai.",
            "Pakistan is a country in South Asia. Its capital is Islamabad. It became independent on 14 August 1947, and its official name is the Islamic Republic of Pakistan. Urdu is the national language, while English is also widely used in government and administration."
        ),
        Fact(
            setOf("pakistan means", "pakistan meaning", "meaning of pakistan", "what is the meaning of pakistan", "what does pakistan mean", "pakistan ka matlab", "pakistan means in urdu"),
            "Meaning of Pakistan",
            "Pakistan ke naam ka aam matlab **'Pak logon ki sarzameen' ya 'Land of the Pure'** samjha jata hai. Yeh Persian/Urdu ke lafz **pak** (paak ya saaf) aur **-stan** (sarzameen ya jagah) se mil kar bana hai. Choudhry Rahmat Ali ne 1933 mein is naam ko apne pamphlet mein pesh kiya tha.",
            "Pakistan is commonly interpreted as **'Land of the Pure'**, combining the Persian/Urdu word **pak** (pure) with **-stan** (land or place). Choudhry Rahmat Ali proposed the name in his 1933 pamphlet."
        ),
        Fact(
            setOf("science", "what is science", "whats science", "science kya hai", "science means", "meaning of science"),
            "Science",
            "Science ya science ka matlab qudrati duniya ko observation, evidence aur experiments ke zariye samajhne ka munazzam tareeqa hai. Misal ke taur par, science mein hum sawal karte hain, test karte hain aur evidence ki bunyaad par natija nikalte hain.",
            "Science is the systematic study of the natural world through observation, evidence, testing and experimentation. It helps us develop and revise explanations based on evidence."
        ),
        Fact(
            setOf("first prime minister of pakistan", "who was the first prime minister of pakistan", "pakistan first prime minister"),
            "Liaquat Ali Khan",
            "Pakistan ke pehle Prime Minister **Liaquat Ali Khan** thay. Unhon ne 15 August 1947 ko ohda sambhala aur 1951 tak Prime Minister rahe.",
            "The first Prime Minister of Pakistan was **Liaquat Ali Khan**. He took office on 15 August 1947 and served until 1951."
        ),
        Fact(
            setOf("first president of the united states", "first president of usa", "who was the first president of america", "first president of america"),
            "George Washington",
            "United States of America ke pehle President **George Washington** thay. Unhon ne 1789 mein ohda sambhala.",
            "The first President of the United States was **George Washington**, who took office in 1789."
        ),
        Fact(
            setOf("first governor general of pakistan", "who was the first governor general of pakistan", "pakistan first governor general"),
            "Muhammad Ali Jinnah",
            "Pakistan ke pehle Governor-General **Muhammad Ali Jinnah** thay, jinhein Quaid-e-Azam bhi kaha jata hai.",
            "The first Governor-General of Pakistan was **Muhammad Ali Jinnah**, also known as Quaid-e-Azam."
        ),
        Fact(
            setOf("first president of pakistan", "who was the first president of pakistan"),
            "Iskander Mirza",
            "Pakistan ke pehle President **Iskander Mirza** thay. Pakistan 1956 mein republic bana tha.",
            "The first President of Pakistan was **Iskander Mirza**. Pakistan became a republic in 1956."
        )
,        Fact(
            setOf("algorithm", "what is algorithm"),
            "Algorithm",
            "Algorithm kisi problem ko solve karne ke liye clear aur ordered instructions ka set hota hai.",
            "An algorithm is a set of clear, ordered instructions used to solve a problem or complete a task."
        ),
        Fact(
            setOf("police", "what is police"),
            "Police",
            "Police aik public law-enforcement service hoti hai jo qanoon par amal, aman-o-aman aur public safety mein madad karti hai.",
            "Police are a public law-enforcement service responsible for enforcing laws, maintaining public order, responding to emergencies, and helping protect people. Their powers must follow applicable laws and official rules."
        ),
        Fact(
            setOf("government", "what is government", "hukumat kya hai"),
            "Government",
            "Government ya hukumat woh nizaam hai jo mulk ko chalata hai. Is ke kaamon mein qawaneen banana, public services dena aur public resources ka intizam shamil hai.",
            "A government is the system or group of institutions that runs a country or region. Its responsibilities include making and applying laws, providing public services, maintaining public administration, and managing public resources."
        ),
        Fact(
            setOf("ethical hacking", "what is ethical hacking"),
            "Ethical Hacking",
            "Ethical hacking mein sirf authorized permission ke saath systems ki security test ki jati hai taa-ke weaknesses ko responsibly fix kiya ja sake.",
            "Ethical hacking is the authorized testing of computer systems to identify security weaknesses so the owner can fix them. Testing must be performed only with explicit permission."
        )
    )

    fun answer(raw: String, language: String = ""): String? {
        val q = normalize(raw)
        if (q.isBlank()) return null

        if (isAppreciation(q)) {
            return if (language.equals("English", true)) {
                "Thank you! I appreciate that. What would you like to explore next?"
            } else {
                "Shukriya! Aapki appreciation ka bohat shukriya. Ab batayein, kis topic par kaam karein?"
            }
        }
        if (isGreeting(q)) {
            return if (language.equals("English", true)) {
                "Hello! I’m ready to help. Ask me a question or tell me what you’re working on."
            } else {
                "Assalam-o-alaikum! Main madad ke liye tayyar hoon. Apna sawal ya kaam batayein."
            }
        }

        val fact = facts.firstOrNull { item -> item.keys.any { normalize(it) == q } }
        if (fact != null) {
            val body = if (language.equals("English", true)) fact.english else fact.romanUrdu
            val note = if (language.equals("English", true)) {
                "Built-in knowledge note: This is a concise general-knowledge answer. Check reliable current sources for detailed or changing information."
            } else {
                "Built-in knowledge note: Yeh mukhtasar aam maloomat hai. Tafseeli ya tabdeel hone wali maloomat ke liye reliable current sources check karein."
            }
            return "${fact.title}\n\n$body\n\n$note"
        }

        // Catch the common mistaken wording without inventing a non-existent US office.
        if ((q.contains("governor general") || q.contains("general governor")) && (q.contains("america") || q.contains("united states") || q.contains("usa"))) {
            return if (language.equals("English", true)) {
                "The United States does not have a Governor-General; that is not a US constitutional office. If you meant the first US President, it was **George Washington** (1789)."
            } else {
                "America (United States) mein Governor-General ka ohda nahi hota. Agar aapka matlab pehle US President se hai, to woh **George Washington** thay (1789)."
            }
        }
        return null
    }

    private fun isAppreciation(q: String): Boolean {
        val phrases = listOf(
            "good job", "great job", "nice work", "well done", "excellent work",
            "you are great", "you are helpful", "you did well", "thanks", "thank you",
            "shabash", "bohat acha", "bohat achha", "acha kaam", "zabardast", "tareef"
        )
        return phrases.any { q == it || q.startsWith("$it ") }
    }

    private fun isGreeting(q: String): Boolean {
        return q in setOf("hi", "hello", "hey", "salam", "assalam o alaikum", "assalamu alaikum", "good morning", "good evening")
    }

    private fun normalize(value: String): String = value.lowercase(Locale.ROOT)
        .replace(Regex("\\bwhat['’]s\\b"), "what is")
        .replace(Regex("\\bwhats\\b"), "what is")
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .removePrefix("please tell me ")
        .removePrefix("who is ")
        .removePrefix("who was ")
        .removePrefix("what is ")
        .removePrefix("tell me ")
        .removePrefix("the ")
        .trim()
}
