package com.shahzad.intelligentai

import org.json.JSONArray
import org.json.JSONObject

internal data class HubPendingAction(
    val id: String,
    val chatId: String,
    val kind: String,
    val payload: String,
    val createdAt: String,
    val error: String = ""
)

/** Deterministic JSON codec for the AES-GCM encrypted offline management queue. */
internal object HubPendingActionCodec {
    fun encode(rows: List<HubPendingAction>): String {
        val json = JSONArray()
        rows.forEach { row ->
            require(row.id.isNotBlank() && row.chatId.isNotBlank() && row.kind.isNotBlank() && row.payload.isNotBlank()) {
                "Pending action identity and payload must be present."
            }
            json.put(
                JSONObject()
                    .put("id", row.id)
                    .put("chatId", row.chatId)
                    .put("kind", row.kind)
                    .put("payload", row.payload)
                    .put("createdAt", row.createdAt)
                    .put("error", row.error)
            )
        }
        return json.toString()
    }

    fun decode(raw: String?): List<HubPendingAction> {
        val rows = runCatching { JSONArray(raw ?: "[]") }.getOrElse { JSONArray() }
        return (0 until rows.length()).mapNotNull { index ->
            rows.optJSONObject(index)?.let { row ->
                HubPendingAction(
                    id = row.optString("id"),
                    chatId = row.optString("chatId"),
                    kind = row.optString("kind"),
                    payload = row.optString("payload"),
                    createdAt = row.optString("createdAt"),
                    error = row.optString("error")
                )
            }
        }.filter {
            it.id.isNotBlank() && it.chatId.isNotBlank() && it.kind.isNotBlank() && it.payload.isNotBlank()
        }
    }
}
