package com.shahzad.intelligentai

import org.json.JSONArray
import org.json.JSONObject

data class ChatMessage(val id: String, val role: String, val text: String, val createdAt: Long)

/** Encrypted local chat archive backed by SecureVault; no API or network required. */
object ChatHistoryStore {
    private const val KEY = "chat_history_v1"
    fun load(vault: SecureVault): List<ChatMessage> {
        val raw = vault.get(KEY) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                ChatMessage(item.optString("id"), item.optString("role"), item.optString("text"), item.optLong("createdAt"))
            }
        }.getOrDefault(emptyList())
    }
    fun append(vault: SecureVault, role: String, text: String) {
        if (text.isBlank()) return
        val messages = (load(vault) + ChatMessage(java.util.UUID.randomUUID().toString(), role, text, System.currentTimeMillis())).takeLast(200)
        val array = JSONArray()
        messages.forEach { message ->
            array.put(JSONObject().put("id", message.id).put("role", message.role).put("text", message.text).put("createdAt", message.createdAt))
        }
        vault.put(KEY, array.toString())
    }
    fun clear(vault: SecureVault) = vault.remove(KEY)
}