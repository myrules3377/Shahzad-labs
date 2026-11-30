package com.shahzad.intelligentai

/** Offline logic and information-structuring helpers; supplied text is not treated as verified evidence. */
object ReasoningToolEngine {
    fun run(number: Int, input: String): String {
        val topic = input.trim().replace(Regex("\\s+"), " ").take(300)
        require(topic.isNotBlank()) { "Topic ya sawal enter karein." }
        return when (number) {
            86 -> questionConverter(topic)
            87 -> informationStructure(topic)
            88 -> psychologyLiteracy(topic)
            89 -> argumentMap(topic)
            else -> throw IllegalArgumentException("Unknown reasoning tool: $number")
        }
    }

    private fun questionConverter(topic: String): String {
        return "LOGICAL QUESTION BUILDER\\nOriginal topic/request:\\n" + topic +
            "\\n\\nClear main question:\\nWhat is the central issue or concept in this topic?" +
            "\\n\\nAnalytical follow-up questions:\\n" +
            "1. What exactly does the key term mean?\\n" +
            "2. Why is this topic important, and to whom?\\n" +
            "3. How does it work, step by step?\\n" +
            "4. What evidence or reliable sources support the main claims?\\n" +
            "5. What assumptions, limitations or alternative explanations exist?\\n" +
            "6. What real-life example could test the explanation?\\n\\n" +
            "Use only the questions that fit the topic; this conversion does not verify factual claims."
    }

    private fun informationStructure(raw: String): String {
        val sentences = raw.split(Regex("(?<=[.!?۔])\\\\s+|\\\\n+")).map { it.trim() }.filter { it.isNotBlank() }
        val what = sentences.filter { Regex("(?i)\\\\b(is|are|means|defined|refers to|what)\\\\b").containsMatchIn(it) }
        val why = sentences.filter { Regex("(?i)\\\\b(because|reason|purpose|benefit|important|why|cause)\\\\b").containsMatchIn(it) }
        val how = sentences.filter { Regex("(?i)\\\\b(works|process|method|steps|how|through|using)\\\\b").containsMatchIn(it) }
        val key = sentences.take(8)
        fun section(title: String, lines: List<String>, fallback: String): String {
            val body = lines.distinct().take(5).joinToString("\\\\n") { "• " + it }.ifBlank { fallback }
            return title + "\\\\n" + body
        }
        return listOf(
            section("WHAT", what, "No clear definition appears in the supplied text."),
            section("WHY", why, "The reason or purpose is not explicit in the supplied text."),
            section("HOW", how, "The process is not explicit in the supplied text."),
            section("KEY POINTS", key, "No key points could be extracted.")
        ).joinToString("\\\\n\\\\n") + "\\\\n\\\\nNote: Missing details are not guessed."
    }

    private fun psychologyLiteracy(topic: String): String {
        return "HUMAN PSYCHOLOGY & BIAS LITERACY\\nTopic: " + topic +
            "\\n\\nPatterns worth recognizing:\\n" +
            "• Confirmation bias — giving extra weight to information that agrees with an existing belief.\\n" +
            "• Anchoring — relying too heavily on the first number or idea encountered.\\n" +
            "• Availability heuristic — judging likelihood by examples that come easily to mind.\\n" +
            "• Social proof — assuming something is correct because many people appear to accept it.\\n" +
            "• Framing effect — reacting differently depending on how the same information is presented.\\n\\n" +
            "Safe use: Recognize these patterns in everyday decisions, advertising and online claims. Check evidence, consider alternatives and respect other people's choices. This tool supports awareness, not manipulation."
    }

    private fun argumentMap(raw: String): String {
        val parts = raw.split(Regex("(?<=[.!?])\\\\s+|\\\\n+")).map { it.trim() }.filter { it.isNotBlank() }
        val premises = parts.take(4).joinToString("\\\\n") { "• " + it }.ifBlank { "• No distinct premise was identified." }
        return "LOGIC & ARGUMENT MAP\\nSupplied material:\\n" + raw +
            "\\n\\nPossible premises:\\n" + premises +
            "\\n\\nConclusion:\\n• Identify the statement the author wants the reader to accept; it is not verified automatically." +
            "\\n\\nEvidence check:\\n• Which premise has a source or observable evidence?\\n• Are there hidden assumptions or missing steps?\\n• What is one reasonable alternative explanation?\\n• Does the conclusion follow from the premises?" +
            "\\n\\nThis is a structure aid, not an automatic proof of truth."
    }
}