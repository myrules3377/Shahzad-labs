package com.shahzad.intelligentai

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ChatMessage(val id: String, val role: String, val text: String, val createdAt: Long)

/** Encrypted, offline message-by-message archive backed by SecureVault; no API or network required. */
object ChatHistoryStore {
    private const val INDEX_KEY = "chat_history_index_v2"
    private const val LEGACY_KEY = "chat_history_v1"
    private fun scope(userId: String) = userId.filter { it.isLetterOrDigit() }.ifBlank { "default" }
    private fun indexKey(userId: String) = "chat_history_index_v2_" + scope(userId)
    private fun legacyKey(userId: String) = "chat_history_v1_" + scope(userId)
    private fun messageKey(userId: String, id: String) = "chat_message_" + scope(userId) + "_" + id

    fun loadRecent(vault: SecureVault, userId: String = "default", limit: Int = 40): List<ChatMessage> {
        val safeLimit = limit.coerceIn(1, 200)
        val ids = runCatching { JSONArray(vault.get(indexKey(userId)) ?: "[]") }.getOrNull()
            ?: return migrateLegacy(vault, userId).takeLast(safeLimit)
        val start = (ids.length() - safeLimit).coerceAtLeast(0)
        return (start until ids.length()).mapNotNull { index ->
            val id = ids.optString(index)
            val raw = vault.get(messageKey(userId, id)) ?: return@mapNotNull null
            runCatching {
                val item = JSONObject(raw)
                ChatMessage(id, item.optString("role"), item.optString("text"), item.optLong("createdAt"))
            }.getOrNull()
        }
    }

    fun load(vault: SecureVault, userId: String = "default"): List<ChatMessage> {
        val ids = runCatching { JSONArray(vault.get(indexKey(userId)) ?: "[]") }.getOrNull()
        if (ids != null) {
            return (0 until ids.length()).mapNotNull { i ->
                val id = ids.optString(i)
                val raw = vault.get(messageKey(userId, id)) ?: return@mapNotNull null
                runCatching {
                    val item = JSONObject(raw)
                    ChatMessage(id, item.optString("role"), item.optString("text"), item.optLong("createdAt"))
                }.getOrNull()
            }
        }
        return migrateLegacy(vault, userId)
    }

    fun append(vault: SecureVault, role: String, text: String, userId: String = "default") {
        if (text.isBlank()) return
        val id = UUID.randomUUID().toString()
        val item = JSONObject().put("role", role).put("text", text).put("createdAt", System.currentTimeMillis())
        vault.put(messageKey(userId, id), item.toString())
        val key = indexKey(userId)
        val ids = JSONArray(vault.get(key) ?: "[]").put(id)
        vault.put(key, ids.toString())
    }

    /** Idempotently stores a server message under its stable ID for encrypted offline backup. */
    fun upsert(vault: SecureVault, userId: String, messageId: String, role: String, text: String, createdAt: Long) {
        val safeId = messageId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(100)
        require(safeId.isNotBlank()) { "A valid local message ID is required." }
        if (text.isBlank()) return
        val key = messageKey(userId, safeId)
        val existing = runCatching { JSONObject(vault.get(key) ?: "{}") }.getOrElse { JSONObject() }
        existing.put("role", role).put("text", text).put("createdAt", createdAt)
        vault.put(key, existing.toString())
        val index = indexKey(userId)
        val ids = runCatching { JSONArray(vault.get(index) ?: "[]") }.getOrElse { JSONArray() }
        if ((0 until ids.length()).none { ids.optString(it) == safeId }) {
            ids.put(safeId)
            vault.put(index, ids.toString())
        }
    }

    fun remove(vault: SecureVault, userId: String, messageId: String): Boolean = delete(vault, userId, messageId)

    fun update(vault: SecureVault, userId: String, messageId: String, updatedText: String): Boolean {
        val text = updatedText.trim()
        if (text.isBlank()) return false
        val key = messageKey(userId, messageId)
        val raw = vault.get(key) ?: return false
        val item = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        item.put("text", text)
        item.put("editedAt", System.currentTimeMillis())
        vault.put(key, item.toString())
        return true
    }

    fun delete(vault: SecureVault, userId: String, messageId: String): Boolean {
        val key = indexKey(userId)
        val ids = runCatching { JSONArray(vault.get(key) ?: "[]") }.getOrNull() ?: return false
        val remaining = JSONArray()
        var found = false
        for (i in 0 until ids.length()) {
            val id = ids.optString(i)
            if (id == messageId) found = true else remaining.put(id)
        }
        if (!found) return false
        vault.remove(messageKey(userId, messageId))
        vault.put(key, remaining.toString())
        return true
    }

    fun clear(vault: SecureVault, userId: String = "default") {
        val key = indexKey(userId)
        val ids = runCatching { JSONArray(vault.get(key) ?: "[]") }.getOrNull()
        if (ids != null) for (i in 0 until ids.length()) vault.remove(messageKey(userId, ids.optString(i)))
        vault.remove(key)
        vault.remove(legacyKey(userId))
    }

    private fun migrateLegacy(vault: SecureVault, userId: String): List<ChatMessage> {
        val raw = vault.get(legacyKey(userId)) ?: return emptyList()
        val old = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val migrated = mutableListOf<ChatMessage>()
        val ids = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank { UUID.randomUUID().toString() }
            val role = item.optString("role")
            val text = item.optString("text")
            val created = item.optLong("createdAt")
            vault.put(messageKey(userId, id), JSONObject().put("role", role).put("text", text).put("createdAt", created).toString())
            ids.put(id)
            migrated.add(ChatMessage(id, role, text, created))
        }
        vault.put(indexKey(userId), ids.toString())
        vault.remove(legacyKey(userId))
        return migrated
    }
}