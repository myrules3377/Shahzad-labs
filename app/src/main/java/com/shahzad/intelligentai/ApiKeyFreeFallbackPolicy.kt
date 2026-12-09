package com.shahzad.intelligentai

/** Selects the API-key-free algorithm path when no provider credential is configured. */
internal object ApiKeyFreeFallbackPolicy {
    fun shouldUseAlgorithms(apiKey: String?): Boolean = apiKey.isNullOrBlank()
}
