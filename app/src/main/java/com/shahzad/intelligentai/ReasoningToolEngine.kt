package com.shahzad.intelligentai

/** Offline reasoning helpers. They organize supplied text and do not claim hidden context or external verification. */
object ReasoningToolEngine {
    fun run(number: Int, input: String): String {
        val text = input.trim().replace(Regex("[\\t\\r ]+"), " ").replace(Regex("\\n{3,}"), "\n\n").take(5000)
        require(text.isNotBlank()) { "Topic ya sawal enter karein." }
        return when (number) {
            86 -> questionConverter(text)
            87 -> informationStructure(text)
            88 -> psychologyLiteracy(text)
            89 -> argumentMap(text)
            90 -> contextWeaver(text)
            91 -> studySynth(text)
            92 -> nextSteps(text)
            93 -> classicPuzzle(text)
            94 -> switchesBulbs()
            95 -> truthLiar(text)
            96 -> sequence(text)
            97 -> constraintPlanner(text)
            98 -> probability(text)
            99 -> lateral(text)
            100 -> taskDecomposer(text)
            101 -> qualityAudit(text)
            102 -> compress(text)
            103 -> decisionMatrix(text)
            104 -> assumptionAudit(text)
            else -> throw IllegalArgumentException("Unknown reasoning tool: $number")
        }
    }

    private fun questionConverter(topic: String) =
        "LOGICAL QUESTION BUILDER\nTopic: $topic\n\n1. What exactly is the main issue?\n2. Why does it matter?\n3. How does it work?\n4. What evidence supports the claims?\n5. Which assumptions or alternatives should be checked?\n6. What example could test the explanation?\n\nThese are prompts for analysis, not verified conclusions."

    private fun informationStructure(raw: String): String {
        val parts = raw.split(Regex("(?<=[.!?۔])\\s+|\\n+")).map { it.trim() }.filter { it.isNotBlank() }
        fun pick(pattern: String, fallback: String) = parts.filter {
            Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(it)
        }.take(5).joinToString("\n") { "• $it" }.ifBlank { fallback }
        return "WHAT\n" + pick(
            "\\b(is|are|means|defined|refers to|hai|hain|matlab|kehlata|kehlati)\\b|ہے|ہیں|مطلب|کہلاتا",
            "Definition not explicit in supplied text."
        ) + "\n\nWHY\n" + pick(
            "\\b(because|reason|purpose|benefit|important|cause|kyun|wajah|maqsad|faida|is liye)\\b|کیوں|وجہ|مقصد|فائدہ|اس لیے",
            "Reason not explicit in supplied text."
        ) + "\n\nHOW\n" + pick(
            "\\b(works|process|method|steps|through|using|kaise|tareeqa|amal|qadam|istemal)\\b|کیسے|طریقہ|عمل|مراحل|استعمال",
            "Process not explicit in supplied text."
        ) + "\n\nKEY POINTS\n" + parts.take(8).joinToString("\n") { "• $it" } +
            "\n\nMissing details are not guessed."
    }

    private fun psychologyLiteracy(topic: String) =
        "HUMAN PSYCHOLOGY & BIAS LITERACY\nTopic: $topic\n\n• Confirmation bias: favoring information that agrees with an existing belief.\n• Anchoring: relying too heavily on the first information encountered.\n• Availability heuristic: estimating likelihood from examples that come easily to mind.\n• Social proof: treating popularity as evidence.\n• Framing effect: reacting differently to equivalent information presented differently.\n\nUse this for awareness and careful decisions, not manipulation."

    private fun argumentMap(raw: String): String {
        val parts = raw.split(Regex("(?<=[.!?])\\s+|\n+")).filter { it.isNotBlank() }
        return "ARGUMENT MAP\nSupplied material: $raw\n\nPossible premises:\n" +
            parts.take(5).joinToString("\n") { "• $it" }.ifBlank { "• No distinct premise identified." } +
            "\n\nConclusion: Identify the claim the author wants accepted.\nEvidence checks: Are sources supplied? Are assumptions hidden? Does the conclusion follow? What alternative explanation exists?\n\nThis structure does not prove the claims."
    }

    private fun contextWeaver(raw: String): String {
        val units = raw.split(Regex("(?<=[.!?۔])\\s+|\\n+")).map { it.trim() }.filter { it.isNotBlank() }
        fun select(pattern: String, fallback: String) = units.filter {
            Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(it)
        }.take(6).joinToString("\n") { "• $it" }.ifBlank { fallback }
        val goal = units.firstOrNull() ?: raw
        val questions = units.filter {
            it.contains("?") || Regex("(?i)\\b(unclear|missing|need to know|not sure|pata nahi|kya chahiye)\\b").containsMatchIn(it)
        }.take(5)
        return buildString {
            append("CONTEXT & THREAD BRIEF\nGOAL / TOPIC\n• ").append(goal).append("\n\n")
            append("KNOWN CONTEXT\n").append(units.take(6).joinToString("\n") { "• $it" }).append("\n\n")
            append("DECISIONS\n").append(select(
                "\\b(decided|selected|chosen|agreed|we will|must use|final choice|confirmed)\\b|\\b(final|chun liya|tay hua|faisla|karna hai)\\b",
                "• No explicit decision phrase was found; confirm decisions rather than assuming them."
            )).append("\n\n")
            append("CONSTRAINTS\n").append(select(
                "\\b(must|only|never|do not|don't|avoid|limit|cannot|required|blocked)\\b|\\b(lazmi|sirf|mat karo|nahin karna|zaroori|mana)\\b",
                "• No explicit constraint phrase was found."
            )).append("\n\n")
            append("OPEN QUESTIONS\n").append(questions.joinToString("\n") { "• $it" }
                .ifBlank { "• No explicit open question was found." })
            append("\n\nNEXT CHECKPOINT\n• Re-check the last stated pending action against the confirmed goal.\n")
            append("\nNote: This tool analyzes only text supplied in this request; it does not read hidden chats or create permanent memory.")
        }
    }

    private fun studySynth(raw: String): String {
        val sentences = raw.split(Regex("(?<=[.!?۔])\\s+|\\n+"))
            .map { it.trim().trim('-', '•', ' ') }
            .filter { it.length >= 12 }
            .distinct()
        val lines = raw.lines().map { it.trim().trim('-', '•', ' ') }
            .filter { it.length >= 8 }.distinct()
        val sourceUnits = (sentences + lines).distinct()
        val stopWords = setOf("the", "and", "for", "that", "this", "with", "from", "into", "are", "was", "were", "have", "has", "had", "which", "what", "when", "where", "while", "about", "then", "than", "their", "there", "these", "those", "because", "also", "your", "you", "they", "them", "is", "of", "to", "in", "on", "a", "an")
        val frequencies = Regex("[\\p{L}\\p{N}]{3,}").findAll(raw.lowercase())
            .map { it.value }.filterNot { it in stopWords }
            .groupingBy { it }.eachCount()
        val ranked = sourceUnits.mapIndexed { index, sentence ->
            val words = Regex("[\\p{L}\\p{N}]{3,}").findAll(sentence.lowercase()).map { it.value }.toList()
            val score = words.sumOf { frequencies[it] ?: 0 }.toDouble() / words.size.coerceAtLeast(1)
            Triple(sentence, score, index)
        }.sortedWith(compareByDescending<Triple<String, Double, Int>> { it.second }.thenBy { it.third })
        val core = sentences.firstOrNull { Regex("(?i)\\b(is|are|means|refers to|defined as|consists of)\\b").containsMatchIn(it) }
            ?: sentences.firstOrNull() ?: raw.take(240)
        val keyFacts = ranked.take(6).map { it.first }
        val contrast = sourceUnits.filter { Regex("(?i)\\b(but|however|whereas|unlike|in contrast|not)\\b").containsMatchIn(it) }.take(3)
        return buildString {
            append("STUDY & EXAM QUICK SHEET\n")
            append("CORE IDEA\n• ").append(core).append("\n\n")
            append("KEY FACTS FROM YOUR NOTES\n")
            if (keyFacts.isEmpty()) append("• No sufficiently detailed statements were found in the supplied notes.\n")
            else keyFacts.forEach { append("• ").append(it).append('\n') }
            append("\nEXAM EXPLANATION\n")
            keyFacts.take(5).forEachIndexed { index, fact -> append(index + 1).append(". ").append(fact).append('\n') }
            append("\nCOMMON CONFUSIONS / CONTRASTS\n")
            if (contrast.isEmpty()) append("• No explicit contrast was found in the supplied notes.\n")
            else contrast.forEach { append("• ").append(it).append('\n') }
            append("\nQUICK SELF-CHECK\n1. Explain the core idea without looking at the notes.\n2. Recall two key facts and describe how they connect.\n3. Give an example supported by the notes.\n")
            append("\nScope: extractive revision sheet based only on the supplied text; missing syllabus facts are not invented.")
        }
    }
    private fun nextSteps(raw: String) =
        "SMART FOLLOW-UP & NEXT STEPS\nCurrent request: $raw\n\nMOST USEFUL FOLLOW-UP\n• What exact result or format is needed, if not already specified?\n\nNEXT ACTIONS\n1. Confirm the goal and constraints already stated.\n2. Gather only missing information.\n3. Complete the smallest useful step.\n4. Check the result against the original goal."

    private fun classicPuzzle(raw: String) =
        "CLASSIC LOGIC PUZZLE ANALYSIS\nPuzzle: $raw\n\n1. List every stated clue.\n2. Convert each clue into a constraint.\n3. Test candidate cases against all constraints.\n4. Reject any case that contradicts even one clue.\n5. State the surviving solution and why it fits.\n\nIf the full clues are not included, send the complete puzzle for a unique solution."

    private fun switchesBulbs() =
        "THREE SWITCHES & THREE BULBS — SOLUTION\n\nAssumption: The three bulbs are in a separate room, each switch controls exactly one bulb, and a bulb becomes warm after being on for a few minutes. You may visit the bulb room only once.\n\n1. Turn switch A on for several minutes.\n2. Turn switch A off.\n3. Turn switch B on.\n4. Enter the bulb room once.\n\nIdentify them:\n• The bulb that is ON belongs to switch B.\n• The bulb that is OFF but warm belongs to switch A.\n• The bulb that is OFF and cool belongs to switch C.\n\nWHY IT WORKS: You use two clues—light and residual warmth—so three different states identify all three switches."

    private fun truthLiar(raw: String) =
        "TRUTH-TELLER / LIAR ANALYSIS\nPuzzle: $raw\n\nMethod:\n1. Write each person's possible type (truth-teller or liar).\n2. Assume one assignment at a time.\n3. A truth-teller's statement must be true; a liar's statement must be false.\n4. Reject assignments that contradict any statement.\n5. Keep only assignments consistent with every clue.\n\nA unique answer requires the exact statements and rules."

    private fun sequence(raw: String): String {
        val values = Regex("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)")
            .findAll(raw)
            .mapNotNull { it.value.toDoubleOrNull() }
            .toList()
        if (values.size < 4) {
            return "NUMBER & PATTERN REASONING\nSequence: $raw\n\nAt least four numeric terms are needed for this automatic pattern check. A shorter sequence can fit many different rules, so I will not guess the next term."
        }
        fun same(items: List<Double>): Boolean =
            items.isNotEmpty() && items.all { kotlin.math.abs(it - items.first()) < 1e-9 }
        val differences = values.zipWithNext { a, b -> b - a }
        val ratios = values.zipWithNext { a, b -> if (kotlin.math.abs(a) < 1e-9) Double.NaN else b / a }
        val secondDifferences = differences.zipWithNext { a, b -> b - a }
        val next = when {
            same(differences) -> values.last() + differences.last()
            ratios.all { it.isFinite() } && same(ratios) -> values.last() * ratios.last()
            secondDifferences.size >= 2 && same(secondDifferences) ->
                values.last() + differences.last() + secondDifferences.last()
            else -> null
        }
        fun format(value: Double): String =
            if (kotlin.math.abs(value - value.toLong()) < 1e-9) value.toLong().toString()
            else "%.6f".format(java.util.Locale.ROOT, value).trimEnd('0').trimEnd('.')
        return buildString {
            append("NUMBER & PATTERN REASONING\nTerms: ")
            append(values.joinToString(", ") { format(it) })
            if (next == null) {
                append("\n\nNo simple constant-difference, constant-ratio or constant-second-difference rule was confirmed.")
                append("\nThe sequence may use an alternating or custom rule; more context is needed.")
            } else {
                val rule = when {
                    same(differences) -> "constant difference of ${format(differences.first())}"
                    ratios.all { it.isFinite() } && same(ratios) -> "constant ratio of ${format(ratios.first())}"
                    else -> "constant second difference of ${format(secondDifferences.first())}"
                }
                append("\n\nDetected rule: ").append(rule)
                append("\nNext term under this rule: ").append(format(next))
                append("\n\nCaution: other rules can fit a finite sequence; this is the simplest detected pattern, not a mathematical proof of uniqueness.")
            }
        }
    }

    private fun constraintPlanner(raw: String) =
        "CONSTRAINT PUZZLE PLANNER\nPuzzle: $raw\n\nENTITIES: List people, objects, days or locations.\nSLOTS: List positions or categories to fill.\nFIXED CLUES: Record direct assignments.\nEXCLUSIONS: Record what cannot be true.\nRELATIONSHIPS: Record before/after, next to, or matching rules.\nCHECK: Test every proposed arrangement against every clue.\n\nNo arrangement is asserted until all clues are supplied and checked."

    private fun probability(raw: String) =
        "PROBABILITY & CONDITIONAL REASONING\nProblem: $raw\n\n1. Define the sample space.\n2. Count equally likely outcomes only when they really are equally likely.\n3. Identify whether events are independent.\n4. For conditional probability, restrict the sample space to the condition.\n5. State assumptions and show the calculation.\n\nExact numerical result needs the complete problem data."

    private fun lateral(raw: String) =
        "LATERAL THINKING REVIEW\nRiddle: $raw\n\n1. Separate stated facts from assumptions.\n2. Check whether a word has more than one ordinary meaning.\n3. Consider time, perspective and omitted context.\n4. Test each interpretation against every clue.\n5. Prefer the solution requiring the fewest extra assumptions.\n\nIf several interpretations fit, the riddle is ambiguous."

    private fun taskDecomposer(raw: String) =
        "MULTI-STEP TASK PLAN\nGoal: $raw\n\n1. Define the finished result.\n2. List prerequisites and constraints.\n3. Break the work into small ordered actions.\n4. Add a checkpoint after each major action.\n5. Verify the final result against the goal.\n\nFIRST ACTION: Start with the smallest step that can be completed and checked now."

    private fun qualityAudit(raw: String) =
        "ANSWER QUALITY AUDIT\nText: $raw\n\nCheck:\n• Claims with no evidence or source.\n• Statements that conflict with each other.\n• Missing dates, units, definitions or conditions.\n• Certainty stronger than the evidence allows.\n• Conclusions that do not follow from the stated facts.\n\nThis is a review checklist; each flagged issue should be verified in context."

    private fun compress(raw: String): String {
        val units = raw.split(Regex("(?<=[.!?۔])\\s+|\\n+"))
            .map { it.trim().trim('-', '•', ' ') }
            .filter { it.length >= 12 }
            .distinct()
        if (units.isEmpty()) return "FAST EXPLANATION\n$raw"
        if (units.size <= 3) return "CONCISE VERSION\n" + units.joinToString("\n")
        val stopWords = setOf("the", "and", "for", "that", "this", "with", "from", "into", "are", "was", "were", "have", "has", "had", "which", "what", "when", "where", "while", "about", "then", "than", "their", "there", "these", "those", "because", "also", "your", "you", "they", "them", "is", "of", "to", "in", "on", "a", "an")
        val frequency = Regex("[\\p{L}\\p{N}]{3,}").findAll(raw.lowercase())
            .map { it.value }.filterNot { it in stopWords }.groupingBy { it }.eachCount()
        val ranked = units.mapIndexed { index, sentence ->
            val words = Regex("[\\p{L}\\p{N}]{3,}").findAll(sentence.lowercase()).map { it.value }.toList()
            val score = words.sumOf { frequency[it] ?: 0 }.toDouble() / words.size.coerceAtLeast(1)
            Triple(sentence, score, index)
        }
        val selected = ranked.sortedWith(compareByDescending<Triple<String, Double, Int>> { it.second }.thenBy { it.third })
            .take(4).sortedBy { it.third }.map { it.first }
        val caveats = units.filter {
            Regex("(?i)\\b(but|however|although|except|unless|not|limitation|risk|warning)\\b|\\b(lekin|magar|siwaye|jab tak nahi)\\b").containsMatchIn(it)
        }.take(2)
        return buildString {
            append("CONCISE VERSION\n")
            selected.forEach { append("• ").append(it).append('\n') }
            if (caveats.isNotEmpty()) {
                append("\nIMPORTANT QUALIFICATIONS\n")
                caveats.forEach { append("• ").append(it).append('\n') }
            }
            append("\nMethod: extractive compression from supplied text; key qualifications are retained where detected.")
        }
    }

    private fun decisionMatrix(raw: String) =
        "COMPARE & DECISION MATRIX\nOptions / criteria: $raw\n\n| Criterion | Option A | Option B |\n|---|---|---|\n| Cost | Not supplied | Not supplied |\n| Reliability | Not supplied | Not supplied |\n| Ease of use | Not supplied | Not supplied |\n| Main limitation | Not supplied | Not supplied |\n\nRecommendation: Choose only after filling the unknown values with evidence. No option is assumed to be better."

    private fun assumptionAudit(raw: String) =
        "EDGE-CASE & ASSUMPTION AUDIT\nScenario: $raw\n\nASSUMPTIONS\n• What must be true for the plan or claim to work?\n\nBOUNDARIES\n• What happens with empty, unusually large, missing or invalid input?\n\nFAILURE CASES\n• What if a dependency, network or permission is unavailable?\n\nVERIFICATION\n• Test normal, boundary and failure cases.\n\nPrioritize cases that could change the conclusion or cause data loss."
}
