package com.shahzad.intelligentai

internal data class GeneratedIdea(
    val title: String,
    val problem: String,
    val solution: String,
    val firstStep: String,
    val difficulty: String
)

internal object IdeaGenerationEngine {
    val categories = listOf("Apps & Technology", "Study & Learning", "Business & Community", "Creative & Content")

    private data class Blueprint(val title: String, val problem: String, val solution: String, val firstStep: String, val difficulty: String)

    fun generate(topic: String, category: String): List<GeneratedIdea> {
        val subject = topic.trim().replace(Regex("\\s+"), " ").take(120)
        require(subject.isNotBlank()) { "Pehle apna topic ya problem likhein." }
        val rows = when (category) {
            "Study & Learning" -> listOf(
                Blueprint("Smart revision planner", "Learners ko $subject ke topics revise karne ka clear order nahi milta.", "Topic list, short notes, reminders aur self-check quizzes ko ek simple planner mein jama karein.", "5 topics aur 10 practice questions ka sample set banayein.", "Easy"),
                Blueprint("Explain-it-simply library", "$subject ke mushkil concepts samajhna time leta hai.", "Har concept ko simple explanation, example aur 3-question check ke saath dikhayein.", "Ek chapter ke 3 concepts likh kar test karein.", "Easy"),
                Blueprint("Study progress tracker", "Students ko pata nahi chalta ke kis topic mein practice baqi hai.", "Completed lessons, quiz scores aur weak topics ka private progress board banayein.", "Ek local progress screen aur 3 sample lessons banayein.", "Medium"),
                Blueprint("Peer question exchange", "Students ke useful sawalat aur explanations scattered rehte hain.", "Moderated question board jahan students topic ke mutabiq sawal aur reviewed answers share karein.", "Rules aur report option ke saath text-only prototype banayein.", "Medium"),
                Blueprint("Offline flashcard kit", "Internet slow ho to revision ruk jati hai.", "Saved flashcards aur spaced-revision reminders offline available hon.", "20 flashcards ka local prototype banayein.", "Easy")
            )
            "Business & Community" -> listOf(
                Blueprint("Local service directory", "$subject ke aas paas reliable services dhoondna mushkil ho sakta hai.", "Verified listings, categories, opening details aur contact options ka directory banayein.", "10 sample listings aur verification checklist tayar karein.", "Medium"),
                Blueprint("Community request board", "Local needs aur volunteer offers ek jagah nazar nahi aate.", "Requests ko category, location area aur status ke saath organize karein.", "Non-sensitive sample requests ke saath prototype banayein.", "Medium"),
                Blueprint("Small seller catalogue", "Chhote sellers apne products ko asani se showcase nahi kar pate.", "Simple product cards, availability aur direct contact details dikhayein.", "5 sample products aur seller consent flow banayein.", "Easy"),
                Blueprint("Skill swap circle", "Log skills seekhna chahte hain lekin learning partners nahi milte.", "Members apni offered aur wanted skills list karein; safe matching rules rakhein.", "Interest form aur moderation rules design karein.", "Medium"),
                Blueprint("Appointment reminder tool", "$subject se related appointments miss ho sakti hain.", "Local reminders, confirmation state aur simple calendar list provide karein.", "Ek reminder flow aur notification test banayein.", "Easy")
            )
            "Creative & Content" -> listOf(
                Blueprint("Story idea studio", "$subject par fresh content angles sochna mushkil hota hai.", "Audience, format aur key message ke mutabiq original outlines generate karein.", "3 audiences aur 3 formats ke sample outlines banayein.", "Easy"),
                Blueprint("Visual brief builder", "Creative projects ke liye requirements aksar incomplete hoti hain.", "Goal, audience, style, dimensions aur must-have details ka reusable brief banayein.", "Ek one-page brief template tayar karein.", "Easy"),
                Blueprint("Short lesson series", "$subject ko chhote digestible lessons mein samjhana useful ho sakta hai.", "5–10 minute lesson outlines, recap cards aur mini quizzes banayein.", "Pehle 3 lessons ka storyboard likhein.", "Medium"),
                Blueprint("Community showcase", "Achhe student ya creator projects ko organized showcase nahi milta.", "Consent-based gallery with title, summary, category and feedback rules.", "3 sample projects aur submission guidelines banayein.", "Medium"),
                Blueprint("Content repurposing planner", "Ek useful topic ko multiple formats mein convert karna time leta hai.", "Article, short post, quiz aur presentation outline ka content plan banayein.", "Ek topic se 4 format outlines tayar karein.", "Easy")
            )
            else -> listOf(
                Blueprint("Problem-to-solution mini app", "$subject se related ek specific task users ke liye difficult hai.", "Ek focused app flow banayein jo ek problem ko minimum steps mein solve kare.", "Target user aur ek core task define karein.", "Easy"),
                Blueprint("Personal knowledge organizer", "$subject ke notes, links aur files scattered rehte hain.", "Tags, search aur saved summaries ke saath local-first organizer banayein.", "10 sample entries aur search prototype banayein.", "Medium"),
                Blueprint("Smart checklist assistant", "$subject ke repeated tasks bhoolna ya track karna mushkil hota hai.", "Reusable checklist, progress state aur reminders add karein.", "Ek checklist aur completion flow test karein.", "Easy"),
                Blueprint("Learning-by-doing simulator", "$subject ko sirf theory se samajhna mushkil ho sakta hai.", "Small interactive exercises aur instant rule-based feedback dein.", "3 safe exercises aur expected answers likhein.", "Medium"),
                Blueprint("Public information guide", "$subject ke bare mein trusted information dhoondna confusing ho sakta hai.", "Official sources, date labels aur simple summaries ko ek guide mein jama karein.", "5 authoritative sources aur update policy identify karein.", "Medium")
            )
        }
        return rows.map { GeneratedIdea(it.title, it.problem, it.solution, it.firstStep, it.difficulty) }
    }
}
