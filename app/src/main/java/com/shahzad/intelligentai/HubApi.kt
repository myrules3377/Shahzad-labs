package com.shahzad.intelligentai

import android.util.Base64

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

class HubApiException(
    val statusCode: Int,
    message: String,
    val quotaEnforced: Boolean = false,
    val localFallbackAllowed: Boolean = true
) : IllegalStateException(message)

object HubApi {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private fun endpoint(baseUrl: String, path: String): URL {
        val base = baseUrl.trim().trimEnd('/')
        val uri = java.net.URI(base)
        require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
            uri.userInfo == null && uri.query == null && uri.fragment == null) {
            "Backend URL HTTPS hona chahiye."
        }
        return URL(base + path)
    }

    suspend fun request(
        baseUrl: String,
        token: String,
        method: String,
        path: String,
        body: JSONObject? = null,
        connectTimeoutMs: Int = 10_000,
        readTimeoutMs: Int = 30_000
    ): JSONObject = withContext(Dispatchers.IO) {
        val connection = endpoint(baseUrl, path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = connectTimeoutMs.coerceIn(1_000, 30_000)
            connection.readTimeout = readTimeoutMs.coerceIn(1_000, 30_000)
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val errorBody = runCatching { JSONObject(raw) }.getOrNull()
                val message = errorBody?.optString("error")
                throw HubApiException(
                    code,
                    if (code == 401) "Aapka login session expire ya invalid ho gaya hai. Dobara Login karein." else message?.takeIf { it.isNotBlank() } ?: "Server request failed (HTTP $code).",
                    quotaEnforced = errorBody?.optBoolean("quotaEnforced", false) == true,
                    localFallbackAllowed = errorBody?.optBoolean("localFallbackAllowed", true) != false
                )
            }
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        } finally { connection.disconnect() }
    }

    suspend fun register(baseUrl: String, userId: String, name: String, password: String, publicKey: String, gender: String, policyVersion: Int, privateKeyBackup: JSONObject): String {
        val response = request(baseUrl, "", "POST", "/v1/auth/register",
            JSONObject().put("userId", userId).put("displayName", name).put("password", password)
                .put("publicKey", publicKey).put("gender", gender)
                .put("policyVersion", policyVersion).put("policyConsent", true)
                .put("privateKeyBackup", privateKeyBackup))
        return response.getString("accessToken")
    }

    suspend fun loginAccount(baseUrl: String, userId: String, password: String): JSONObject =
        request(baseUrl, "", "POST", "/v1/auth/login",
            JSONObject().put("userId", userId).put("password", password))

    suspend fun login(baseUrl: String, userId: String, password: String): String =
        loginAccount(baseUrl, userId, password).getString("accessToken")

    suspend fun updateAccountProfile(baseUrl: String, token: String, displayName: String, gender: String): JSONObject =
        request(baseUrl, token, "PATCH", "/v1/account/profile",
            JSONObject().put("displayName", displayName).put("gender", gender))

    suspend fun changeAccountPassword(baseUrl: String, token: String, currentPassword: String, newPassword: String, backup: JSONObject): JSONObject =
        request(baseUrl, token, "POST", "/v1/account/password",
            JSONObject().put("currentPassword", currentPassword).put("newPassword", newPassword).put("privateKeyBackup", backup))

    suspend fun rotateAdminAccessCode(baseUrl: String, token: String, currentCode: String, newCode: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/admin/credentials/code",
            JSONObject().put("currentCode", currentCode).put("newCode", newCode))

    suspend fun getKeyBackup(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/account/key-backup")

    suspend fun saveKeyBackup(baseUrl: String, token: String, backup: JSONObject) {
        request(baseUrl, token, "POST", "/v1/account/key-backup", JSONObject().put("backup", backup))
    }

    suspend fun createChat(
        baseUrl: String, token: String, memberIds: List<String>,
        name: String = "", icon: String = "👥"
    ): String =
        request(baseUrl, token, "POST", "/v1/chats",
            JSONObject().put("memberIds", JSONArray(memberIds)).put("name", name).put("icon", icon))
            .getString("chatId")

    suspend fun createChannel(baseUrl: String, token: String, name: String, description: String, icon: String = "📢"): JSONObject =
        request(baseUrl, token, "POST", "/v1/channels",
            JSONObject().put("name", name).put("description", description).put("icon", icon))
            .optJSONObject("channel") ?: JSONObject()

    suspend fun channels(baseUrl: String, token: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/channels").optJSONArray("channels") ?: JSONArray()

    suspend fun subscribeChannel(baseUrl: String, token: String, channelId: String) {
        request(baseUrl, token, "POST", "/v1/channels/${java.net.URLEncoder.encode(channelId, "UTF-8")}/subscribe")
    }

    suspend fun channelMembers(baseUrl: String, token: String, channelId: String): JSONArray {
        val encoded = java.net.URLEncoder.encode(channelId, "UTF-8")
        return request(baseUrl, token, "GET", "/v1/channels/$encoded/members").optJSONArray("members") ?: JSONArray()
    }

    suspend fun channelRecipientPublicKeys(baseUrl: String, token: String, channelId: String): List<String> {
        val encoded = java.net.URLEncoder.encode(channelId, "UTF-8")
        val rows = request(baseUrl, token, "GET", "/v1/channels/$encoded/recipient-keys").optJSONArray("publicKeys") ?: JSONArray()
        return (0 until rows.length()).map { rows.optString(it) }.filter { it.isNotBlank() }
    }

    suspend fun channelPosts(baseUrl: String, token: String, channelId: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/channels/${java.net.URLEncoder.encode(channelId, "UTF-8")}/posts")

    suspend fun publishChannelPost(baseUrl: String, token: String, channelId: String, envelope: JSONObject): JSONObject =
        request(baseUrl, token, "POST", "/v1/channels/${java.net.URLEncoder.encode(channelId, "UTF-8")}/posts",
            JSONObject().put("envelope", envelope))

    suspend fun uploadChannelMedia(
        baseUrl: String, token: String, channelId: String, fileName: String,
        encryptedEnvelope: ByteArray, mimeType: String, originalSize: Long
    ): JSONObject = withContext(Dispatchers.IO) {
        val safeChannelId = java.net.URLEncoder.encode(channelId, "UTF-8")
        val connection = endpoint(baseUrl, "/v1/channels/$safeChannelId/media").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 120_000
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(encryptedEnvelope.size)
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            connection.setRequestProperty("X-File-Name", fileName.take(120))
            connection.setRequestProperty("X-File-Mime-Type", mimeType.take(120))
            connection.setRequestProperty("X-File-Original-Size", originalSize.coerceAtLeast(0L).toString())
            connection.outputStream.use { it.write(encryptedEnvelope); it.flush() }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException(
                runCatching { JSONObject(raw).optString("error") }.getOrNull().orEmpty()
                    .ifBlank { "Channel media upload failed (HTTP $code)." }
            )
            JSONObject(raw)
        } finally { connection.disconnect() }
    }

    suspend fun downloadChannelMedia(baseUrl: String, token: String, channelId: String, postId: String): ByteArray =
        withContext(Dispatchers.IO) {
            val safeChannelId = java.net.URLEncoder.encode(channelId, "UTF-8")
            val safePostId = java.net.URLEncoder.encode(postId, "UTF-8")
            val connection = endpoint(baseUrl, "/v1/channels/$safeChannelId/media/$safePostId").openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 15_000
                connection.readTimeout = 120_000
                connection.setRequestProperty("Authorization", "Bearer $token")
                if (connection.responseCode !in 200..299) throw IllegalStateException("Channel media download failed (HTTP ${connection.responseCode}).")
                connection.inputStream.use { it.readBytes() }
            } finally { connection.disconnect() }
        }

    suspend fun updateChannelMemberVisibility(baseUrl: String, token: String, channelId: String, visibility: String): JSONObject =
        request(baseUrl, token, "PATCH", "/v1/channels/${java.net.URLEncoder.encode(channelId, "UTF-8")}/member-visibility",
            JSONObject().put("visibility", visibility))

    suspend fun channelLeadership(baseUrl: String, token: String, channelId: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/channels/${java.net.URLEncoder.encode(channelId, "UTF-8")}/leadership")

    suspend fun updateChannelLeaders(baseUrl: String, token: String, channelId: String, leaderIds: List<String>): JSONObject =
        request(baseUrl, token, "PATCH", "/v1/channels/${java.net.URLEncoder.encode(channelId, "UTF-8")}/leaders",
            JSONObject().put("leaderIds", JSONArray(leaderIds)))

    suspend fun updateChannelMiniLeaders(baseUrl: String, token: String, channelId: String, leaderId: String?, userIds: List<String>): JSONObject {
        val body = JSONObject().put("userIds", JSONArray(userIds))
        leaderId?.takeIf { it.isNotBlank() }?.let { body.put("leaderId", it) }
        return request(baseUrl, token, "PATCH", "/v1/channels/${java.net.URLEncoder.encode(channelId, "UTF-8")}/mini-leaders", body)
    }

    suspend fun transferChannelOwnership(baseUrl: String, token: String, channelId: String, newOwnerId: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/channels/${java.net.URLEncoder.encode(channelId, "UTF-8")}/transfer-ownership",
            JSONObject().put("newOwnerId", newOwnerId))

    suspend fun leaveChannel(baseUrl: String, token: String, channelId: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/channels/${java.net.URLEncoder.encode(channelId, "UTF-8")}/leave", JSONObject())

    suspend fun groupAdmins(baseUrl: String, token: String, chatId: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/admins")
            .optJSONArray("admins") ?: JSONArray()

    suspend fun updateGroupAdmin(baseUrl: String, token: String, chatId: String, userId: String, appoint: Boolean): JSONObject =
        request(baseUrl, token, if (appoint) "POST" else "DELETE",
            "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/admins", JSONObject().put("userId", userId))

    suspend fun addGroupMembers(baseUrl: String, token: String, chatId: String, userIds: List<String>): JSONObject =
        request(baseUrl, token, "POST", "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/members",
            JSONObject().put("userIds", JSONArray(userIds)))

    suspend fun removeGroupMember(baseUrl: String, token: String, chatId: String, userId: String): JSONObject =
        request(baseUrl, token, "DELETE", "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/members",
            JSONObject().put("userId", userId))

    suspend fun updateGroupDetails(baseUrl: String, token: String, chatId: String, name: String, icon: String, description: String = ""): JSONObject =
        request(baseUrl, token, "PATCH", "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/details",
            JSONObject().put("name", name).put("icon", icon).put("description", description))

    suspend fun uploadGroupPhoto(baseUrl: String, token: String, chatId: String, mimeType: String, imageData: String): JSONObject =
        request(baseUrl, token, "PUT", "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/photo",
            JSONObject().put("mimeType", mimeType).put("imageData", imageData))

    suspend fun groupPhoto(baseUrl: String, token: String, chatId: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/photo")
            .optJSONObject("photo") ?: JSONObject()

    suspend fun createGroupInvite(baseUrl: String, token: String, chatId: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/invite-link", JSONObject())

    suspend fun revokeGroupInvite(baseUrl: String, token: String, chatId: String): JSONObject =
        request(baseUrl, token, "DELETE", "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/invite-link", JSONObject())

    suspend fun acceptGroupInvite(baseUrl: String, token: String, inviteToken: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/group-invites/accept", JSONObject().put("token", inviteToken))

    suspend fun leaveGroup(baseUrl: String, token: String, chatId: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/leave", JSONObject())

    suspend fun moderateGroupMessage(baseUrl: String, token: String, chatId: String, messageId: String): JSONObject =
        request(baseUrl, token, "DELETE", "/v1/groups/${java.net.URLEncoder.encode(chatId, "UTF-8")}/messages/${java.net.URLEncoder.encode(messageId, "UTF-8")}", JSONObject())

    suspend fun updateChatSettings(
        baseUrl: String, token: String, chatId: String,
        pinned: Boolean? = null, mutedUntil: String? = null,
        locked: Boolean? = null, disappearingSeconds: Int? = null
    ): JSONObject {
        val body = JSONObject().put("chatId", chatId)
        pinned?.let { body.put("pinned", it) }
        mutedUntil?.let { body.put("mutedUntil", it) }
        locked?.let { body.put("locked", it) }
        disappearingSeconds?.let { body.put("disappearingSeconds", it) }
        return request(baseUrl, token, "POST", "/v1/chat-settings", body)
    }

    suspend fun updateMessageState(baseUrl: String, token: String, messageId: String, read: Boolean? = null, starred: Boolean? = null): JSONObject {
        val body = JSONObject().put("messageId", messageId)
        read?.let { body.put("read", it) }
        starred?.let { body.put("starred", it) }
        return request(baseUrl, token, "POST", "/v1/messages/state", body)
    }

    suspend fun chatSettings(baseUrl: String, token: String, chatId: String): JSONObject {
        val encoded = java.net.URLEncoder.encode(chatId, "UTF-8")
        return request(baseUrl, token, "GET", "/v1/chat-settings?chatId=$encoded")
    }

    suspend fun markChatRead(baseUrl: String, token: String, chatId: String) {
        request(baseUrl, token, "POST", "/v1/chats/$chatId/read", JSONObject())
    }

    suspend fun markMessageDelivered(baseUrl: String, token: String, messageId: String) {
        request(baseUrl, token, "POST", "/v1/messages/$messageId/delivered", JSONObject())
    }

    suspend fun blockChatUser(baseUrl: String, token: String, targetUserId: String, chatId: String) {
        request(baseUrl, token, "POST", "/v1/chat-blocks",
            JSONObject().put("targetUserId", targetUserId).put("chatId", chatId))
    }

    suspend fun contacts(baseUrl: String, token: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/contacts").optJSONArray("contacts") ?: JSONArray()

    suspend fun saveContact(baseUrl: String, token: String, targetUserId: String, displayName: String) {
        request(baseUrl, token, "POST", "/v1/contacts",
            JSONObject().put("targetUserId", targetUserId).put("displayName", displayName))
    }

    suspend fun updatePresence(baseUrl: String, token: String, chatId: String, typing: Boolean) {
        request(baseUrl, token, "POST", "/v1/chat-presence",
            JSONObject().put("chatId", chatId).put("typing", typing))
    }

    suspend fun chatPresence(baseUrl: String, token: String, chatId: String): JSONObject {
        val encoded = java.net.URLEncoder.encode(chatId, "UTF-8")
        return request(baseUrl, token, "GET", "/v1/chat-presence?chatId=$encoded")
    }

    suspend fun blockUser(baseUrl: String, token: String, chatId: String, targetUserId: String) {
        request(baseUrl, token, "POST", "/v1/chat-blocks",
            JSONObject().put("chatId", chatId).put("targetUserId", targetUserId))
    }

    suspend fun unblockUser(baseUrl: String, token: String, targetUserId: String) {
        request(baseUrl, token, "DELETE", "/v1/chat-blocks/$targetUserId")
    }

    suspend fun blockedUsers(baseUrl: String, token: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/chat-blocks").optJSONArray("blockedUsers") ?: JSONArray()

    suspend fun reportUser(baseUrl: String, token: String, chatId: String, targetUserId: String, reason: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/chat-reports",
            JSONObject().put("chatId", chatId).put("targetUserId", targetUserId).put("reason", reason))

    suspend fun chats(baseUrl: String, token: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/chats").optJSONArray("chats") ?: JSONArray()

    suspend fun searchUsers(baseUrl: String, token: String, prefix: String): JSONArray {
        val encoded = java.net.URLEncoder.encode(prefix, "UTF-8")
        return request(baseUrl, token, "GET", "/v1/users?q=$encoded").optJSONArray("users") ?: JSONArray()
    }

    suspend fun allUsers(baseUrl: String, token: String): JSONArray = searchUsers(baseUrl, token, "")

    suspend fun uploadFile(
        baseUrl: String,
        token: String,
        chatId: String,
        fileName: String,
        encryptedEnvelope: ByteArray,
        mimeType: String = "application/octet-stream",
        originalSize: Long = encryptedEnvelope.size.toLong(),
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): JSONObject = withContext(Dispatchers.IO) {
        val connection = endpoint(baseUrl, "/v1/drive/upload").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 90_000
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(encryptedEnvelope.size)
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            connection.setRequestProperty("X-Chat-Id", chatId)
            connection.setRequestProperty("X-File-Name", fileName.take(120))
            connection.setRequestProperty("X-File-Mime-Type", mimeType.take(120))
            connection.setRequestProperty("X-File-Original-Size", originalSize.coerceAtLeast(0L).toString())
            connection.outputStream.use { output ->
                var offset = 0
                val chunkSize = 64 * 1024
                while (offset < encryptedEnvelope.size) {
                    val count = minOf(chunkSize, encryptedEnvelope.size - offset)
                    output.write(encryptedEnvelope, offset, count)
                    offset += count
                    withContext(Dispatchers.Main) { onProgress(offset.toLong(), encryptedEnvelope.size.toLong()) }
                }
                output.flush()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException(
                runCatching { JSONObject(raw).optString("error") }.getOrNull().orEmpty()
                    .ifBlank { "Attachment upload failed (HTTP $code)." }
            )
            JSONObject(raw)
        } finally { connection.disconnect() }
    }

    suspend fun downloadFile(baseUrl: String, token: String, fileId: String): ByteArray =
        withContext(Dispatchers.IO) {
            val safeId = java.net.URLEncoder.encode(fileId, "UTF-8")
            val connection = endpoint(baseUrl, "/v1/drive/files/$safeId").openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 15_000
                connection.readTimeout = 90_000
                connection.setRequestProperty("Authorization", "Bearer $token")
                if (connection.responseCode !in 200..299) throw IllegalStateException("Attachment download failed (HTTP ${connection.responseCode}).")
                val maximumBytes = 35 * 1024 * 1024
                val declaredLength = connection.contentLengthLong
                require(declaredLength <= maximumBytes.toLong()) { "Encrypted attachment exceeds the 35 MB download limit." }
                connection.inputStream.use { input ->
                    val initialCapacity = if (declaredLength > 0) minOf(declaredLength.toInt(), 1024 * 1024) else 64 * 1024
                    val output = java.io.ByteArrayOutputStream(initialCapacity)
                    val buffer = ByteArray(64 * 1024)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= maximumBytes) { "Encrypted attachment exceeds the 35 MB download limit." }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
            } finally { connection.disconnect() }
        }

    suspend fun health(baseUrl: String): JSONObject =
        request(baseUrl, "", "GET", "/health")

    suspend fun publicKey(baseUrl: String, token: String, userId: String): String =
        request(baseUrl, token, "GET", "/v1/users/$userId/public-key").getString("publicKey")

    suspend fun publicKeys(baseUrl: String, token: String, userIds: List<String>): Map<String, String> {
        require(userIds.isNotEmpty() && userIds.size <= 5000) { "Public key batch must contain 1–5000 user IDs." }
        val response = request(
            baseUrl, token, "POST", "/v1/users/public-keys",
            JSONObject().put("userIds", JSONArray(userIds.distinct()))
        )
        val rows = response.optJSONArray("publicKeys") ?: JSONArray()
        return buildMap {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val id = row.optString("userId")
                val key = row.optString("publicKey")
                if (id.isNotBlank() && key.isNotBlank()) put(id, key)
            }
        }
    }

    suspend fun messages(baseUrl: String, token: String, chatId: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/chats/$chatId/messages").optJSONArray("messages") ?: JSONArray()

    /** Retries only transient transport/server failures; auth and missing-chat errors stay immediate. */
    suspend fun messagesWithRetry(baseUrl: String, token: String, chatId: String): JSONArray {
        var lastFailure: Exception? = null
        for (attempt in 0..2) {
            try {
                return messages(baseUrl, token, chatId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                lastFailure = failure
                val status = (failure as? HubApiException)?.statusCode
                val retryable = failure is IOException || status == 408 || status == 429 || (status != null && status in 500..599)
                if (!retryable || attempt == 2) break
                delay(450L * (attempt + 1))
            }
        }
        throw lastFailure ?: IllegalStateException("Chat messages could not be refreshed.")
    }

    suspend fun sendMessage(baseUrl: String, token: String, chatId: String, envelope: JSONObject, messageType: String = "text", clientMessageId: String? = null): JSONObject =
        request(baseUrl, token, "POST", "/v1/chats/$chatId/messages",
            JSONObject().put("envelope", envelope).put("messageType", messageType).put("clientMessageId", clientMessageId ?: JSONObject.NULL)).optJSONObject("message") ?: JSONObject()

    suspend fun editMessage(baseUrl: String, token: String, messageId: String, envelope: JSONObject) {
        request(baseUrl, token, "PATCH", "/v1/messages/$messageId", JSONObject().put("envelope", envelope))
    }

    suspend fun deleteMessage(baseUrl: String, token: String, messageId: String) {
        request(baseUrl, token, "DELETE", "/v1/messages/$messageId")
    }

    suspend fun react(baseUrl: String, token: String, messageId: String, reaction: String, commentEnvelope: JSONObject? = null) {
        val body = JSONObject().put("reaction", reaction)
        if (commentEnvelope != null) body.put("commentEnvelope", commentEnvelope)
        request(baseUrl, token, "POST", "/v1/messages/$messageId/reactions", body)
    }

    suspend fun publishStatus(baseUrl: String, token: String, envelope: JSONObject, visibility: String, selectedIds: List<String>): JSONObject =
        request(baseUrl, token, "POST", "/v1/statuses",
            JSONObject().put("envelope", envelope).put("visibility", visibility).put("selectedUserIds", JSONArray(selectedIds)))

    suspend fun statuses(baseUrl: String, token: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/statuses").optJSONArray("statuses") ?: JSONArray()

    suspend fun markStatusViewed(baseUrl: String, token: String, statusId: String) {
        val safeId = java.net.URLEncoder.encode(statusId, "UTF-8")
        request(baseUrl, token, "POST", "/v1/statuses/$safeId/view", JSONObject())
    }

    suspend fun pollRealtime(baseUrl: String, token: String, afterEventId: Long): JSONObject {
        val safeCursor = afterEventId.coerceAtLeast(0L)
        return request(baseUrl, token, "GET", "/v1/realtime/poll?after=$safeCursor")
    }

    fun connectRealtime(baseUrl: String, token: String, onEvent: (JSONObject) -> Unit): WebSocket {
        val wsBase = baseUrl.trim().trimEnd('/').replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
        val request = Request.Builder().url("$wsBase/v1/realtime").header("Authorization", "Bearer $token").build()
        return httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { onEvent(JSONObject(text)) }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onEvent(JSONObject().put("type", "connection_error").put("message", "Realtime connection lost. Reconnecting…"))
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                onEvent(JSONObject().put("type", "connection_closed").put("code", code))
            }
        })
    }

    suspend fun adminSetupStatus(baseUrl: String): JSONObject =
        request(baseUrl, "", "GET", "/v1/admin/setup/status")

    suspend fun adminSetup(baseUrl: String, setupToken: String, email: String, password: String, adminCode: String, legacyMasterCode: String = ""): JSONObject {
        val body = JSONObject().put("setupToken", setupToken).put("email", email)
            .put("password", password).put("adminCode", adminCode)
        if (legacyMasterCode.isNotBlank()) body.put("legacyMasterCode", legacyMasterCode)
        return request(baseUrl, "", "POST", "/v1/admin/setup", body)
    }

    suspend fun adminUnlock(baseUrl: String, adminCode: String): String =
        request(baseUrl, "", "POST", "/v1/admin/unlock",
            JSONObject().put("adminCode", adminCode)).getString("accessToken")

    suspend fun adminRegisterChatPublicKey(baseUrl: String, token: String, publicKey: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/admin/chat-key", JSONObject().put("publicKey", publicKey))

    suspend fun adminChatMessages(baseUrl: String, token: String, query: String = "", before: String = "", beforeId: String = "", limit: Int = 200): JSONArray {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val cursor = java.net.URLEncoder.encode(before, "UTF-8")
        val cursorId = java.net.URLEncoder.encode(beforeId, "UTF-8")
        val boundedLimit = limit.coerceIn(1, 200)
        return request(baseUrl, token, "GET", "/v1/admin/messages?q=$encoded&before=$cursor&beforeId=$cursorId&limit=$boundedLimit")
            .optJSONArray("messages") ?: JSONArray()
    }

    suspend fun adminSendChatMessage(baseUrl: String, token: String, chatId: String, envelope: JSONObject): JSONObject {
        val safeChatId = java.net.URLEncoder.encode(chatId, "UTF-8")
        return request(baseUrl, token, "POST", "/v1/admin/chats/$safeChatId/messages",
            JSONObject().put("envelope", envelope))
    }

    suspend fun adminChats(baseUrl: String, token: String, query: String = ""): JSONArray {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        return request(baseUrl, token, "GET", "/v1/admin/chats?q=$encoded").optJSONArray("chats") ?: JSONArray()
    }

    suspend fun adminUiConfig(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/ui-config").optJSONObject("uiConfig") ?: JSONObject()

    suspend fun adminPolicy(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/policy")

    suspend fun saveAdminPolicyDraft(baseUrl: String, token: String, pages: JSONArray): JSONObject =
        request(baseUrl, token, "PATCH", "/v1/admin/policy", JSONObject().put("pages", pages))

    suspend fun publishAdminPolicy(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/admin/policy/publish", JSONObject())

    suspend fun publicPolicy(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/policy")

    suspend fun policyStatus(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/policy/status")

    suspend fun acceptPublicPolicy(baseUrl: String, token: String, version: Int): JSONObject =
        request(baseUrl, token, "POST", "/v1/policy/accept", JSONObject().put("version", version).put("consent", true))

    suspend fun rejectPublicPolicy(baseUrl: String, token: String, version: Int): JSONObject =
        request(baseUrl, token, "POST", "/v1/policy/reject", JSONObject().put("version", version))

    suspend fun deleteAdminPolicy(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "DELETE", "/v1/admin/policy", JSONObject())

    suspend fun publicUiConfig(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/ui-config").optJSONObject("uiConfig") ?: JSONObject()

    suspend fun updateAdminUiConfig(baseUrl: String, token: String, config: JSONObject): JSONObject =
        request(baseUrl, token, "PATCH", "/v1/admin/ui-config", config)

    suspend fun adminModeration(baseUrl: String, token: String, action: String, targetUserId: String, reason: String, durationHours: Int = 24): JSONObject =
        request(baseUrl, token, "POST", "/v1/admin/moderation",
            JSONObject().put("action", action).put("targetUserId", targetUserId).put("reason", reason).put("durationHours", durationHours))

    suspend fun adminRestrictions(baseUrl: String, token: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/admin/moderation").optJSONArray("restrictions") ?: JSONArray()

    suspend fun reportLinkRisk(baseUrl: String, token: String, riskLevel: String, signalCount: Int = 1): JSONObject =
        request(baseUrl, token, "POST", "/v1/safety/link-event",
            JSONObject().put("riskLevel", riskLevel).put("signalCount", signalCount))

    suspend fun createVipRoom(baseUrl: String, token: String, name: String, durationMinutes: Int, startsAt: String? = null, maxMembers: Int = 20): JSONObject {
        val body = JSONObject().put("name", name).put("durationMinutes", durationMinutes).put("maxMembers", maxMembers)
        startsAt?.takeIf { it.isNotBlank() }?.let { body.put("startsAt", it) }
        return request(baseUrl, token, "POST", "/v1/vip-rooms", body)
    }

    suspend fun joinVipRoom(baseUrl: String, token: String, roomCode: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/vip-rooms/join", JSONObject().put("roomCode", roomCode))

    suspend fun vipRooms(baseUrl: String, token: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/vip-rooms").optJSONArray("rooms") ?: JSONArray()

    suspend fun registerPushToken(baseUrl: String, token: String, pushToken: String, platform: String = "ANDROID"): JSONObject =
        request(baseUrl, token, "POST", "/v1/devices/push-token",
            JSONObject().put("token", pushToken).put("platform", platform))

    suspend fun wallpapers(baseUrl: String, token: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/wallpapers").optJSONArray("wallpapers") ?: JSONArray()

    suspend fun wallpaperCatalog(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/wallpapers")

    suspend fun uploadAdminWallpaper(baseUrl: String, token: String, title: String, mimeType: String, imageBytes: ByteArray): JSONObject =
        request(baseUrl, token, "POST", "/v1/admin/wallpapers",
            JSONObject().put("title", title).put("mimeType", mimeType)
                .put("imageBase64", Base64.encodeToString(imageBytes, Base64.NO_WRAP)))
            .optJSONObject("wallpaper") ?: JSONObject()

    suspend fun deleteAdminWallpaper(baseUrl: String, token: String, wallpaperId: String): JSONObject =
        request(baseUrl, token, "DELETE", "/v1/admin/wallpapers/${java.net.URLEncoder.encode(wallpaperId, "UTF-8")}")

    suspend fun adminAiProviders(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/ai/providers")

    suspend fun updateAdminAiProviders(baseUrl: String, token: String, changes: JSONObject): JSONObject =
        request(baseUrl, token, "POST", "/v1/admin/ai/providers", changes)

    suspend fun adminAiProviderRegistry(baseUrl: String, token: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/admin/ai/provider-registry").optJSONArray("providers") ?: JSONArray()

    suspend fun saveAdminAiProvider(baseUrl: String, token: String, changes: JSONObject): JSONObject =
        request(baseUrl, token, "POST", "/v1/admin/ai/provider-registry", changes)

    suspend fun deleteAdminAiProvider(baseUrl: String, token: String, providerId: String): JSONObject =
        request(baseUrl, token, "DELETE", "/v1/admin/ai/provider-registry/" + java.net.URLEncoder.encode(providerId, "UTF-8"))

    suspend fun testAdminAiProvider(baseUrl: String, token: String, providerId: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/admin/ai/provider-registry/" +
            java.net.URLEncoder.encode(providerId, "UTF-8") + "/test", JSONObject())

    suspend fun adminAiQuotaPolicy(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/ai/quota-policy")

    suspend fun updateAdminAiQuotaPolicy(baseUrl: String, token: String, changes: JSONObject): JSONObject =
        request(baseUrl, token, "PATCH", "/v1/admin/ai/quota-policy", changes)

    suspend fun aiChat(baseUrl: String, token: String, prompt: String, toolNumber: Int? = null): JSONObject {
        val body = JSONObject().put("prompt", prompt)
        toolNumber?.let { body.put("toolNumber", it) }
        return request(baseUrl, token, "POST", "/v1/ai/chat", body)
    }

    suspend fun aiTool(baseUrl: String, token: String, prompt: String, toolNumber: Int? = null): JSONObject {
        val body = JSONObject().put("prompt", prompt)
        toolNumber?.let { body.put("toolNumber", it) }
        return request(baseUrl, token, "POST", "/v1/ai/tool", body)
    }

    suspend fun aiSummarize(baseUrl: String, token: String, prompt: String, toolNumber: Int = 3): JSONObject =
        request(baseUrl, token, "POST", "/v1/ai/summarize",
            JSONObject().put("prompt", prompt).put("toolNumber", toolNumber))

    suspend fun aiAttachment(baseUrl: String, token: String, prompt: String, mimeType: String, bytes: ByteArray, toolNumber: Int? = null): JSONObject {
        require(bytes.isNotEmpty() && bytes.size <= 15 * 1024 * 1024) { "AI attachment maximum 15 MB hai." }
        val encoded = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        val body = JSONObject().put("prompt", prompt).put("mimeType", mimeType).put("data", encoded)
            .put("toolNumber", toolNumber ?: 5)
        return request(baseUrl, token, "POST", "/v1/ai/attachment", body)
    }

    suspend fun adminConfig(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/config")

    suspend fun features(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/features")

    suspend fun appBuilderStatus(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/app-builder/status")

    suspend fun confirmAppBuilderPlan(baseUrl: String, token: String, plan: JSONObject): JSONObject =
        request(baseUrl, token, "POST", "/v1/app-builder/confirm",
            JSONObject(plan.toString()).put("confirmed", true))

    suspend fun userMessagingEnabled(baseUrl: String, token: String): Boolean =
        request(
            baseUrl, token, "GET", "/v1/user/messaging-status",
            connectTimeoutMs = 4_000,
            readTimeoutMs = 8_000
        ).optBoolean("enabled", false)

    suspend fun authorizeTool(baseUrl: String, token: String, toolNumber: Int): Boolean =
        request(
            baseUrl, token, "POST", "/v1/tools/authorize",
            JSONObject().put("toolNumber", toolNumber),
            connectTimeoutMs = 4_000,
            readTimeoutMs = 8_000
        ).optBoolean("allowed", false)

    suspend fun updateAdminConfig(baseUrl: String, token: String, changes: JSONObject): JSONObject =
        request(baseUrl, token, "PATCH", "/v1/admin/config", changes)

    suspend fun deployAdminConfig(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/admin/config/deploy", JSONObject())

    suspend fun adminExport(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/export").optJSONObject("export") ?: JSONObject()

    suspend fun adminExportToDrive(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "POST", "/v1/admin/export/drive", JSONObject())

    suspend fun adminUsers(baseUrl: String, token: String): JSONArray =
        request(baseUrl, token, "GET", "/v1/admin/users").optJSONArray("users") ?: JSONArray()

    suspend fun setAdminUserMessagesEnabled(baseUrl: String, token: String, userId: String, enabled: Boolean): JSONObject =
        request(baseUrl, token, "PATCH", "/v1/admin/users/$userId/messages", JSONObject().put("enabled", enabled))

    suspend fun adminAnalytics(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/analytics")

    suspend fun adminUserActivity(baseUrl: String, token: String, userId: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/users/$userId/activity")

    suspend fun selfAwareness(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/self-awareness")

    suspend fun saveSelfAwareness(baseUrl: String, token: String, fields: JSONObject): JSONObject =
        request(baseUrl, token, "PUT", "/v1/self-awareness",
            JSONObject().put("consent", true).put("fields", fields))

    suspend fun revokeSelfAwareness(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "DELETE", "/v1/self-awareness")

    suspend fun adminSelfAwarenessPolicy(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/self-awareness/policy")

    suspend fun updateAdminSelfAwarenessPolicy(
        baseUrl: String, token: String, enabled: Boolean, allowedFields: JSONArray
    ): JSONObject = request(baseUrl, token, "PATCH", "/v1/admin/self-awareness/policy",
        JSONObject().put("enabled", enabled).put("allowedFields", allowedFields))

    suspend fun adminUserSelfAwareness(baseUrl: String, token: String, userId: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/users/$userId/self-awareness")

    suspend fun adminDriveStatus(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/drive/status")

    suspend fun adminDriveConnect(baseUrl: String, token: String): String =
        request(baseUrl, token, "POST", "/v1/admin/drive/connect").getString("authorizationUrl")

    suspend fun adminMonitoring(baseUrl: String, token: String): JSONObject =
        request(baseUrl, token, "GET", "/v1/admin/monitoring")

    suspend fun sendAudit(baseUrl: String, token: String, userId: String, type: String, toolId: String, query: String, category: String) {
        request(baseUrl, token, "POST", "/v1/admin/audit",
            JSONObject().put("type", type).put("toolId", toolId).put("query", query).put("category", category))
    }

    suspend fun sendFeedback(baseUrl: String, token: String, category: String, message: String) {
        request(baseUrl, token, "POST", "/v1/feedback",
            JSONObject().put("category", category).put("message", message))
    }

    suspend fun sendAppIssue(baseUrl: String, token: String, message: String) {
        require(message.isNotBlank() && message.length <= 4000) { "Issue detail 1–4000 characters honi chahiye." }
        request(baseUrl, token, "POST", "/v1/feedback",
            JSONObject().put("category", "app_issue").put("message", message))
    }
}
