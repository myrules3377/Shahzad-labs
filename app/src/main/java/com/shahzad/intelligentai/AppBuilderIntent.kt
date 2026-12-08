package com.shahzad.intelligentai

import org.json.JSONObject
import java.util.Locale

/** Separates software-creation requests from ordinary questions about software. */
object AppBuilderIntent {
    private val informationalLead = Regex(
        "(?i)^(what is|what are|define|explain|describe|meaning of|how does|how do|why does|why do)\\b"
    )
    private val buildVerbs = Regex(
        "(?i)\\b(build|make|create|develop|generate|code|program|design|bana|banao|banaye|tayyar karo)\\b"
    )
    private val productTerms = Regex(
        "(?i)\\b(app|application|calculator|website|web site|software|utility|tool|tracker|timetable|portal|dashboard)\\b"
    )
    private val explicitIntent = Regex(
        "(?i)\\b(i want|i need|make me|build me|create me|develop me|please make|please build|please create|mujhe .* chahiye|mere liye)\\b"
    )

    fun isBuildRequest(raw: String): Boolean {
        val text = raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        if (text.isBlank()) return false
        if (informationalLead.containsMatchIn(text) && !buildVerbs.containsMatchIn(text)) return false
        val hasProduct = productTerms.containsMatchIn(text)
        if (!hasProduct) return false
        val hasAction = buildVerbs.containsMatchIn(text) || explicitIntent.containsMatchIn(text)
        return hasAction
    }

    fun requirementsComplete(purpose: String, platform: String, features: String): Boolean =
        purpose.trim().length >= 10 && platform.trim().isNotBlank() && features.trim().length >= 5

    fun approvedPlanJson(request: String, purpose: String, platform: String, features: String): JSONObject =
        JSONObject()
            .put("request", request.trim())
            .put("purpose", purpose.trim())
            .put("platform", platform.trim())
            .put("features", features.trim())
            .put("userConfirmed", true)
            .put("executionStarted", false)

    fun responseForStatus(statusValue: String): String = when (statusValue.uppercase(Locale.ROOT)) {
        "ACTIVE" -> "App Builder ACTIVE hai. Pehle app ka maqsad, target platform aur zaroori features batayein. Koi repository change ya deployment aapki plan review aur explicit confirmation se pehle start nahi hoga."
        "INACTIVE" -> "App Builder ko Admin ne filhal INACTIVE rakha hua hai. Abhi app build start nahi ho sakta; Admin se feature enable karwane ke liye rabta karein."
        "NOT_READY" -> "Aapki request App Builder intent ke taur par samajh aa gayi hai, lekin build workflow abhi configure nahi hua. Abhi koi code, GitHub commit ya APK build start nahi hua. Admin verification ke baad feature available hoga."
        else -> "App Builder service filhal ERROR state mein hai. Aapki request par koi repository ya deployment action perform nahi hua. Thori dair baad dobara koshish karein ya Admin ko report karein."
    }
}
