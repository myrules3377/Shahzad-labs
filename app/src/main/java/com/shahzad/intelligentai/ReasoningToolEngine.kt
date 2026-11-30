package com.shahzad.intelligentai

/** Offline reasoning helpers. They organize supplied text and do not claim hidden context or external verification. */
object ReasoningToolEngine {
    fun run(number: Int, input: String): String {
        val text = input.trim().replace(Regex("\\s+"), " ").take(5000)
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
        "LOGICAL QUESTION BUILDER\\nTopic: $topic\\n\\n1. What exactly is the main issue?\\n2. Why does it matter?\\n3. How does it work?\\n4. What evidence supports the claims?\\n5. Which assumptions or alternatives should be checked?\\n6. What example could test the explanation?\\n\\nThese are prompts for analysis, not verified conclusions."

    private fun informationStructure(raw: String): String {
        val parts = raw.split(Regex("(?<=[.!?۔])\\s+|\\n+")).map { it.trim() }.filter { it.isNotBlank() }
        fun pick(pattern: String, fallback: String) = parts.filter { Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(it) }.take(5).joinToString("\\n") { "• $it" }.ifBlank { fallback }
        return "WHAT\\n" + pick("\\b(is|are|means|defined|refers to)\\b", "Definition not explicit in supplied text.") +
            "\\n\\nWHY\\n" + pick("\\b(because|reason|purpose|benefit|important|cause)\\b", "Reason not explicit in supplied text.") +
            "\\n\\nHOW\\n" + pick("\\b(works|process|method|steps|through|using)\\b", "Process not explicit in supplied text.") +
            "\\n\\nKEY POINTS\\n" + parts.take(8).joinToString("\\n") { "• $it" } + "\\n\\nMissing details are not guessed."
    }

    private fun psychologyLiteracy(topic: String) =
        "HUMAN PSYCHOLOGY & BIAS LITERACY\\nTopic: $topic\\n\\n• Confirmation bias: favoring information that agrees with an existing belief.\\n• Anchoring: relying too heavily on the first information encountered.\\n• Availability heuristic: estimating likelihood from examples that come easily to mind.\\n• Social proof: treating popularity as evidence.\\n• Framing effect: reacting differently to equivalent information presented differently.\\n\\nUse this for awareness and careful decisions, not manipulation."

    private fun argumentMap(raw: String): String {
        val parts = raw.split(Regex("(?<=[.!?])\\s+|\\n+")).filter { it.isNotBlank() }
        return "ARGUMENT MAP\\nSupplied material: $raw\\n\\nPossible premises:\\n" +
            parts.take(5).joinToString("\\n") { "• $it" }.ifBlank { "• No distinct premise identified." } +
            "\\n\\nConclusion: Identify the claim the author wants accepted.\\nEvidence checks: Are sources supplied? Are assumptions hidden? Does the conclusion follow? What alternative explanation exists?\\n\\nThis structure does not prove the claims."
    }

    private fun contextWeaver(raw: String) =
        "CONTEXT & THREAD BRIEF\\nGoal / topic: $raw\\n\\nKNOWN CONTEXT\\n• Only details explicitly present in the supplied message are known.\\n\\nDECISIONS\\n• Extract confirmed choices from the text above; none are inferred.\\n\\nCONSTRAINTS\\n• Preserve stated requirements and boundaries.\\n\\nOPEN QUESTIONS\\n• Identify any missing detail that blocks the next action.\\n\\nNEXT CHECKPOINT\\n• Continue from the last confirmed decision.\\n\\nNote: This tool does not read hidden chats or create permanent memory."

    private fun studySynth(raw: String) =
        "STUDY & EXAM QUICK SHEET\\nTopic / notes: $raw\\n\\nCORE IDEA\\n• Write the one-sentence definition here, using the supplied material.\\n\\nKEY FACTS\\n• Extract dates, terms, formulas or principles stated in the notes.\\n\\nEXAM EXPLANATION\\n• Explain the concept in ordered steps.\\n\\nCOMMON CONFUSION\\n• Contrast similar terms and mark missing information.\\n\\nQUICK SELF-CHECK\\n1. Define the main concept.\\n2. Explain one important relationship.\\n3. Give one example.\\n\\nThis is a structured revision scaffold; it does not invent syllabus facts."

    private fun nextSteps(raw: String) =
        "SMART FOLLOW-UP & NEXT STEPS\\nCurrent request: $raw\\n\\nMOST USEFUL FOLLOW-UP\\n• What exact result or format is needed, if not already specified?\\n\\nNEXT ACTIONS\\n1. Confirm the goal and constraints already stated.\\n2. Gather only missing information.\\n3. Complete the smallest useful step.\\n4. Check the result against the original goal."

    private fun classicPuzzle(raw: String) =
        "CLASSIC LOGIC PUZZLE ANALYSIS\\nPuzzle: $raw\\n\\n1. List every stated clue.\\n2. Convert each clue into a constraint.\\n3. Test candidate cases against all constraints.\\n4. Reject any case that contradicts even one clue.\\n5. State the surviving solution and why it fits.\\n\\nIf the full clues are not included, send the complete puzzle for a unique solution."

    private fun switchesBulbs() =
        "THREE SWITCHES & THREE BULBS — SOLUTION\\n\\nAssumption: The three bulbs are in a separate room, each switch controls exactly one bulb, and a bulb becomes warm after being on for a few minutes. You may visit the bulb room only once.\\n\\n1. Turn switch A on for several minutes.\\n2. Turn switch A off.\\n3. Turn switch B on.\\n4. Enter the bulb room once.\\n\\nIdentify them:\\n• The bulb that is ON belongs to switch B.\\n• The bulb that is OFF but warm belongs to switch A.\\n• The bulb that is OFF and cool belongs to switch C.\\n\\nWHY IT WORKS: You use two clues—light and residual warmth—so three different states identify all three switches."

    private fun truthLiar(raw: String) =
        "TRUTH-TELLER / LIAR ANALYSIS\\nPuzzle: $raw\\n\\nMethod:\\n1. Write each person's possible type (truth-teller or liar).\\n2. Assume one assignment at a time.\\n3. A truth-teller's statement must be true; a liar's statement must be false.\\n4. Reject assignments that contradict any statement.\\n5. Keep only assignments consistent with every clue.\\n\\nA unique answer requires the exact statements and rules."

    private fun sequence(raw: String) =
        "NUMBER & PATTERN REASONING\\nSequence: $raw\\n\\nCheck in this order:\\n• Differences between adjacent terms.\\n• Ratios or multiplication/division.\\n• Alternating subsequences.\\n• Squares, cubes or familiar number families.\\n• Position-based or repeating rules.\\n\\nGive the simplest rule that fits all terms. A short sequence can support multiple possible patterns, so uniqueness may not be guaranteed."

    private fun constraintPlanner(raw: String) =
        "CONSTRAINT PUZZLE PLANNER\\nPuzzle: $raw\\n\\nENTITIES: List people, objects, days or locations.\\nSLOTS: List positions or categories to fill.\\nFIXED CLUES: Record direct assignments.\\nEXCLUSIONS: Record what cannot be true.\\nRELATIONSHIPS: Record before/after, next to, or matching rules.\\nCHECK: Test every proposed arrangement against every clue.\\n\\nNo arrangement is asserted until all clues are supplied and checked."

    private fun probability(raw: String) =
        "PROBABILITY & CONDITIONAL REASONING\\nProblem: $raw\\n\\n1. Define the sample space.\\n2. Count equally likely outcomes only when they really are equally likely.\\n3. Identify whether events are independent.\\n4. For conditional probability, restrict the sample space to the condition.\\n5. State assumptions and show the calculation.\\n\\nExact numerical result needs the complete problem data."

    private fun lateral(raw: String) =
        "LATERAL THINKING REVIEW\\nRiddle: $raw\\n\\n1. Separate stated facts from assumptions.\\n2. Check whether a word has more than one ordinary meaning.\\n3. Consider time, perspective and omitted context.\\n4. Test each interpretation against every clue.\\n5. Prefer the solution requiring the fewest extra assumptions.\\n\\nIf several interpretations fit, the riddle is ambiguous."

    private fun taskDecomposer(raw: String) =
        "MULTI-STEP TASK PLAN\\nGoal: $raw\\n\\n1. Define the finished result.\\n2. List prerequisites and constraints.\\n3. Break the work into small ordered actions.\\n4. Add a checkpoint after each major action.\\n5. Verify the final result against the goal.\\n\\nFIRST ACTION: Start with the smallest step that can be completed and checked now."

    private fun qualityAudit(raw: String) =
        "ANSWER QUALITY AUDIT\\nText: $raw\\n\\nCheck:\\n• Claims with no evidence or source.\\n• Statements that conflict with each other.\\n• Missing dates, units, definitions or conditions.\\n• Certainty stronger than the evidence allows.\\n• Conclusions that do not follow from the stated facts.\\n\\nThis is a review checklist; each flagged issue should be verified in context."

    private fun compress(raw: String) =
        "FAST EXPLANATION FORMAT\\nMain point: $raw\\n\\nKEY POINTS\\n1. Keep the direct answer first.\\n2. Retain only essential supporting facts.\\n3. Preserve any important limitation.\\n\\nEXAMPLE\\nAdd one short real-life example if it improves understanding."

    private fun decisionMatrix(raw: String) =
        "COMPARE & DECISION MATRIX\\nOptions / criteria: $raw\\n\\n| Criterion | Option A | Option B |\\n|---|---|---|\\n| Cost | Not supplied | Not supplied |\\n| Reliability | Not supplied | Not supplied |\\n| Ease of use | Not supplied | Not supplied |\\n| Main limitation | Not supplied | Not supplied |\\n\\nRecommendation: Choose only after filling the unknown values with evidence. No option is assumed to be better."

    private fun assumptionAudit(raw: String) =
        "EDGE-CASE & ASSUMPTION AUDIT\\nScenario: $raw\\n\\nASSUMPTIONS\\n• What must be true for the plan or claim to work?\\n\\nBOUNDARIES\\n• What happens with empty, unusually large, missing or invalid input?\\n\\nFAILURE CASES\\n• What if a dependency, network or permission is unavailable?\\n\\nVERIFICATION\\n• Test normal, boundary and failure cases.\\n\\nPrioritize cases that could change the conclusion or cause data loss."
}
