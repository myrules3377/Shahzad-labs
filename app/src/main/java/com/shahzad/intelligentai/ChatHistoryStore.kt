package com.shahzad.intelligentai

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ChatMessage(val id: String, val role: String, val text: String, val createdAt: Long)

/** Encrypted, offline message-by-message archive backed by SecureVault; no API or network required. */
object ChatHistoryStore {
    private const val INDEX_KEY = "chat_history_index_v2"
    private const val LEGACY_KEY = "chat_history_v1"
    private fun messageKey(id: String) = "chat_message_" + id

    fun load(vault: SecureVault): List<ChatMessage> {
        val ids = runCatching { JSONArray(vault.get(INDEX_KEY) ?: "[]") }.getOrNull()
        if (ids != null) {
            return (0 until ids.length()).mapNotNull { i ->
                val id = ids.optString(i)
                val raw = vault.get(messageKey(id)) ?: return@mapNotNull null
                runCatching {
                    val item = JSONObject(raw)
                    ChatMessage(id, item.optString("role"), item.optString("text"), item.optLong("createdAt"))
                }.getOrNull()
            }
        }
        return migrateLegacy(vault)
    }

    fun append(vault: SecureVault, role: String, text: String) {
        if (text.isBlank()) return
        val id = UUID.randomUUID().toString()
        val item = JSONObject().put("role", role).put("text", text).put("createdAt", System.currentTimeMillis())
        vault.put(messageKey(id), item.toString())
        val ids = JSONArray(vault.get(INDEX_KEY) ?: "[]").put(id)
        vault.put(INDEX_KEY, ids.toString())
    }

    fun clear(vault: SecureVault) {
        val ids = runCatching { JSONArray(vault.get(INDEX_KEY) ?: "[]") }.getOrNull()
        if (ids != null) for (i in 0 until ids.length()) vault.remove(messageKey(ids.optString(i)))
        vault.remove(INDEX_KEY)
        vault.remove(LEGACY_KEY)
    }

    private fun migrateLegacy(vault: SecureVault): List<ChatMessage> {
        val raw = vault.get(LEGACY_KEY) ?: return emptyList()
        val old = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val migrated = mutableListOf<ChatMessage>()
        val ids = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank { UUID.randomUUID().toString() }
            val role = item.optString("role")
            val text = item.optString("text")
            val created = item.optLong("createdAt")
            vault.put(messageKey(id), JSONObject().put("role", role).put("text", text).put("createdAt", created).toString())
            ids.put(id)
            migrated.add(ChatMessage(id, role, text, created))
        }
        vault.put(INDEX_KEY, ids.toString())
        vault.remove(LEGACY_KEY)
        return migrated
    }
}