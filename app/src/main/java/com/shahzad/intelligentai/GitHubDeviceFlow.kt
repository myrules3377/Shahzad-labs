package com.shahzad.intelligentai

import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GitHubDeviceCode(val userCode: String, val verificationUri: String, val deviceCode: String, val intervalSeconds: Long, val expiresInSeconds: Long)
data class GitHubIdentity(val login: String, val name: String, val avatarUrl: String?)

object GitHubDeviceFlow {
    private const val API = "https://github.com/login/device/code"
    private const val TOKEN = "https://github.com/login/oauth/access_token"
    private const val USER = "https://api.github.com/user"

    suspend fun requestCode(clientId: String): GitHubDeviceCode = withContext(Dispatchers.IO) {
        require(clientId.matches(Regex("[A-Za-z0-9_]{10,80}"))) { "Valid GitHub OAuth App Client ID enter karein." }
        val body = formPost(API, mapOf("client_id" to clientId, "scope" to "repo workflow"))
        GitHubDeviceCode(
            body.getString("user_code"), body.getString("verification_uri"),
            body.getString("device_code"), body.optLong("interval", 5L),
            body.optLong("expires_in", 900L)
        )
    }

    suspend fun awaitToken(clientId: String, code: GitHubDeviceCode, onWaiting: (String) -> Unit): String = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + code.expiresInSeconds * 1000L
        var interval = code.intervalSeconds.coerceAtLeast(5L)
        while (System.currentTimeMillis() < deadline) {
            delay(interval * 1000L)
            val response = formPost(TOKEN, mapOf(
                "client_id" to clientId,
                "device_code" to code.deviceCode,
                "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"
            ))
            when (response.optString("error")) {
                "authorization_pending" -> onWaiting("Browser mein approval ka intezar hai…")
                "slow_down" -> { interval += 5L; onWaiting("GitHub ne polling slow karne ko kaha; dobara intezar…") }
                "expired_token" -> throw IllegalStateException("GitHub sign-in code expire ho gaya. Dobara start karein.")
                "access_denied" -> throw IllegalStateException("GitHub sign-in cancel kar diya gaya.")
                else -> {
                    val token = response.optString("access_token")
                    if (token.isNotBlank()) return@withContext token
                    if (response.has("error")) throw IllegalStateException(response.optString("error_description", response.optString("error")))
                }
            }
        }
        throw IllegalStateException("GitHub sign-in time out ho gaya. Dobara try karein.")
    }

    suspend fun verify(token: String): GitHubIdentity = withContext(Dispatchers.IO) {
        val connection = (URL(USER).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("User-Agent", "Shahzad-premium-Android")
        }
        try {
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("GitHub verification failed (HTTP $code).")
            val json = JSONObject(text)
            GitHubIdentity(json.optString("login"), json.optString("name", json.optString("login")), json.optString("avatar_url").takeIf { it.isNotBlank() })
        } finally { connection.disconnect() }
    }

    suspend fun verifyRepositoryAccess(token: String, owner: String, repository: String): String = withContext(Dispatchers.IO) {
        val address = "https://api.github.com/repos/$owner/$repository"
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("User-Agent", "Shahzad-premium-Android")
        }
        try {
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("GitHub account verified, but repository access failed (HTTP $code). Check private-repository permissions.")
            val json = JSONObject(body)
            if (json.optString("default_branch") != "main") "Repository access verified; default branch is ${json.optString("default_branch")}."
            else "Repository myrules3377/Shahzad-labs access verified (main branch)."
        } finally { connection.disconnect() }
    }
    private fun formPost(address: String, values: Map<String, String>): JSONObject {
        val payload = values.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 15_000; doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", "Shahzad-premium-Android")
        }
        return try {
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("GitHub sign-in endpoint returned HTTP $code.")
            val json = JSONObject(text)
            if (json.has("error") && json.optString("error") !in setOf("authorization_pending", "slow_down", "expired_token", "access_denied")) {
                throw IllegalStateException(json.optString("error_description", json.optString("error")))
            }
            json
        } finally { connection.disconnect() }
    }
    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
}
