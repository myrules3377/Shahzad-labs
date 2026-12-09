package com.shahzad.intelligentai

/**
 * The built-in algorithm/public-web path is independent of the managed AI provider.
 * Only known "AI/tool switch is OFF" responses may fall back, and only when no
 * user-supplied AI key exists. Quota, authentication and unrelated permission
 * failures must remain visible and must never be bypassed.
 */
object LocalAlgorithmFallbackPolicy {
    fun shouldUseLocalFallback(failure: HubApiException, hasUserApiKey: Boolean): Boolean {
        if (hasUserApiKey || failure.statusCode != 403 || failure.quotaEnforced) return false
        val message = failure.message.orEmpty()
        return message.contains("AI tools are currently disabled by the administrator", ignoreCase = true) ||
            message.contains("Agent AI Tools Master is OFF", ignoreCase = true) ||
            message.contains("This Agent AI tool is disabled by Admin", ignoreCase = true)
    }
}
