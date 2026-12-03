package com.shahzad.intelligentai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun AdminControlCenterCard(baseUrl: String, token: String) {
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(JSONObject()) }
    var users by remember { mutableStateOf(JSONArray()) }
    var selectedUser by remember { mutableStateOf("") }
    var activity by remember { mutableStateOf<JSONObject?>(null) }
    var showTools by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }

    fun refresh() {
        scope.launch {
            loading = true
            try {
                config = HubApi.adminConfig(baseUrl, token)
                users = HubApi.adminUsers(baseUrl, token)
                error = ""
            } catch (e: Exception) {
                error = e.message ?: "Admin settings load nahi huin."
            } finally { loading = false }
        }
    }
    LaunchedEffect(baseUrl, token) { refresh() }

    fun save(changes: JSONObject) {
        scope.launch {
            saving = true
            try {
                HubApi.updateAdminConfig(baseUrl, token, changes)
                config = HubApi.adminConfig(baseUrl, token)
                notice = "D1 settings saved."
                error = ""
            } catch (e: Exception) {
                error = e.message ?: "D1 setting save nahi hui."
            } finally { saving = false }
        }
    }

    val features = config.optJSONObject("features") ?: JSONObject()
    val tools = config.optJSONObject("tools") ?: JSONObject()
    val featureRows = listOf(
        "chat_messages" to "Chat / Messages",
        "videos_send" to "Videos Send",
        "audio_voice_send" to "Audio / Voice Send",
        "files_attachments" to "Files / Attachments",
        "statuses" to "Statuses",
        "app_issue" to "App Issue Reports"
    )

    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("ADMIN CONTROL CENTER", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("104 tools aur user features ki settings D1 app_settings mein sync hoti hain.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("All Agent AI Tools", fontWeight = FontWeight.SemiBold)
                    Text(if (config.optBoolean("toolsMasterEnabled", false)) "Master switch: ON" else "Master switch: OFF",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = config.optBoolean("toolsMasterEnabled", true),
                    enabled = !saving && !loading,
                    onCheckedChange = { save(JSONObject().put("toolsMasterEnabled", it)) }
                )
            }
            HorizontalDivider()
            Text("User Features", fontWeight = FontWeight.Bold)
            featureRows.forEach { (key, label) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), fontSize = 13.sp)
                    Switch(
                        checked = features.optBoolean(key, true),
                        enabled = !saving && !loading,
                        onCheckedChange = { save(JSONObject().put("features", JSONObject().put(key, it))) }
                    )
                }
            }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Individual tool switches (1–104)", fontWeight = FontWeight.Bold)
                    Text("Master OFF ho to individual ON hone ke bawajood tools blocked rahenge.",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { showTools = !showTools }) { Text(if (showTools) "Hide" else "Manage") }
            }
            if (showTools) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    ToolRegistry.allTools.sortedBy { it.number }.forEach { tool ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
                                Text("${tool.number}. ${tool.name}", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(tool.sectionId, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = tools.optBoolean(tool.number.toString(), true),
                                enabled = !saving && !loading,
                                onCheckedChange = { enabled ->
                                    save(JSONObject().put("tools", JSONObject().put(tool.number.toString(), enabled)))
                                }
                            )
                        }
                    }
                }
            }
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)

            HorizontalDivider()
            Text("SAFETY MONITOR", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Registered users aur activity metadata. Private chat/file contents client-side encrypted rehte hain; Admin unhein decrypt nahi kar sakta.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Registered users: ${users.length()}", Modifier.weight(1f), fontSize = 12.sp)
                TextButton(onClick = { refresh() }) { Text("Refresh") }
            }
            Column(
                Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                for (i in 0 until users.length()) {
                    val row = users.optJSONObject(i) ?: continue
                    val id = row.optString("userId")
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable {
                            selectedUser = id
                            activity = null
                            scope.launch {
                                try { activity = HubApi.adminUserActivity(baseUrl, token, id); error = "" }
                                catch (e: Exception) { error = e.message ?: "User activity load nahi hui." }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selectedUser == id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(Modifier.padding(9.dp)) {
                            Text(row.optString("displayName", "User") + " • " + id, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("Created: ${row.optString("createdAt")} • Last seen: ${row.optString("lastSeen", "Unknown")}",
                                fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            activity?.let { data ->
                HorizontalDivider()
                Text("Selected user: $selectedUser", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                val chats = data.optJSONArray("chats") ?: JSONArray()
                val messages = data.optJSONArray("messages") ?: JSONArray()
                val attachments = data.optJSONArray("attachments") ?: JSONArray()
                val statuses = data.optJSONArray("statuses") ?: JSONArray()
                Text("Chats: ${chats.length()} • Messages: ${messages.length()} • Attachments: ${attachments.length()} • Statuses: ${statuses.length()}",
                    fontSize = 11.sp)
                Text("Chat records", fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                for (i in 0 until chats.length()) {
                    val chat = chats.optJSONObject(i) ?: continue
                    Text("Chat ${chat.optString("chatId")} • Members: ${chat.optJSONArray("memberIds")?.length() ?: 0} • ${chat.optString("createdAt")}",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Message records (metadata only)", fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                Column(Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                    for (i in 0 until messages.length()) {
                        val msg = messages.optJSONObject(i) ?: continue
                        Text(
                            "${msg.optString("messageType")} • ${msg.optString("createdAt")} • ${msg.optString("contentStorage")}\nID: ${msg.optString("messageId")}",
                            fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text("Uploaded files", fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                for (i in 0 until attachments.length()) {
                    val file = attachments.optJSONObject(i) ?: continue
                    Text("${file.optString("fileName")} • ${file.optString("mimeType")} • ${file.optLong("size")} bytes • ${file.optString("createdAt")} • ${file.optString("fileId")}",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Status records", fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                for (i in 0 until statuses.length()) {
                    val status = statuses.optJSONObject(i) ?: continue
                    Text("${status.optString("visibility")} • ${status.optString("createdAt")} • Expires: ${status.optString("expiresAt")}",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Encrypted content cannot be viewed as plaintext. User reports or consent-based review is required for content moderation.",
                    fontSize = 10.sp, color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}
