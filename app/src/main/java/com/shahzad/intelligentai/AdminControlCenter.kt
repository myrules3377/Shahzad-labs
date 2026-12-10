package com.shahzad.intelligentai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.delay

private suspend fun fetchAdminReviewMessages(baseUrl: String, token: String, vault: SecureVault, query: String = ""): List<Pair<String, String>> {
    val decoded = mutableListOf<Pair<String, String>>()
    var before = ""
    var beforeId = ""
    var page = 0
    do {
        val rows = HubApi.adminChatMessages(baseUrl, token, query, before, beforeId, 200)
        for (i in 0 until rows.length()) {
        val row = rows.optJSONObject(i) ?: continue
        val envelope = row.optJSONObject("envelope") ?: continue
        val receiverIds = row.optJSONArray("receiverVipIds") ?: JSONArray()
        val receiverText = (0 until receiverIds.length()).map { receiverIds.optString(it) }.joinToString(", ")
        val time = runCatching {
            java.time.Instant.parse(row.optString("createdAt")).atZone(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a", java.util.Locale.getDefault()))
        }.getOrDefault(row.optString("createdAt"))
        val plain = runCatching { MessageCrypto.decryptText(vault, "admin", envelope) }
            .getOrElse { "[Unavailable: message is not wrapped for the registered Admin key.]" }
        val display = if (plain.startsWith("@@SHAHZAD_FILE@@")) {
            runCatching {
                val pointer = JSONObject(plain.removePrefix("@@SHAHZAD_FILE@@"))
                val encrypted = HubApi.downloadFile(baseUrl, token, pointer.getString("fileId"))
                val media = MessageCrypto.decryptBytes(vault, "admin", JSONObject(String(encrypted, Charsets.UTF_8)))
                "MEDIA • " + pointer.optString("fileName") + " • " + pointer.optString("mimeType") + " • " + media.size + " bytes (decrypted locally)"
            }.getOrElse { "[Media unavailable: encrypted attachment could not be decrypted with the Admin key.]" }
        } else plain
        val deletedLabel = row.optString("deletedAt").takeIf { it.isNotBlank() && it != "null" }?.let { " • Deleted: $it" }.orEmpty()
        val metadata = "Chat ID: " + row.optString("chatId") + " • Sender VIP ID: " + row.optString("senderVipId") +
            " • Receiver VIP ID: " + receiverText + " • " + time + deletedLabel
        decoded += metadata to display
        }
        page++
        if (query.isBlank() || rows.length() < 200 || page >= 50) break
        val last = rows.optJSONObject(rows.length() - 1) ?: break
        val nextBefore = last.optString("createdAt")
        val nextBeforeId = last.optString("messageId")
        if (nextBefore.isBlank() || nextBeforeId.isBlank() ||
            (nextBefore == before && nextBeforeId == beforeId)) break
        before = nextBefore
        beforeId = nextBeforeId
    } while (true)
    return decoded
}

@Composable
internal fun AdminControlCenterCard(vault: SecureVault, baseUrl: String, token: String) {
    val scope = rememberCoroutineScope()
    val adminScrollState = rememberScrollState()
    val sectionOffsets = remember { mutableStateMapOf<String, Int>() }
    var scrollContainerTop by remember { mutableIntStateOf(0) }
    var activeAdminSection by remember { mutableStateOf("overview") }
    val adminSections = listOf(
        "overview" to "Overview",
        "media" to "Media & Drive",
        "agent" to "Agent & Tools",
        "features" to "User Features",
        "chat" to "Chat & Search",
        "ui" to "UI / Icon Sync",
        "policy" to "Policy Editor",
        "moderation" to "Moderation",
        "integrations" to "Integrations",
        "analytics" to "Analytics",
        "safety" to "Safety",
        "export" to "Backup / Export",
        "users" to "User Directory",
        "history" to "User Chat History"
    )
    fun jumpToAdminSection(id: String) {
        activeAdminSection = id
        scope.launch {
            val target = sectionOffsets[id] ?: return@launch
            adminScrollState.animateScrollTo(target.coerceAtLeast(0))
        }
    }
    var config by remember { mutableStateOf(JSONObject()) }
    var users by remember { mutableStateOf(JSONArray()) }
    var analytics by remember { mutableStateOf(JSONObject()) }
    var selectedUser by remember { mutableStateOf("") }
    var activity by remember { mutableStateOf<JSONObject?>(null) }
    var selectedUserMessages by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var selectedUserLoading by remember { mutableStateOf(false) }
    var selectedUserLoadError by remember { mutableStateOf("") }
    var showTools by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var adminChatMessages by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var adminChatLoading by remember { mutableStateOf(false) }
    var adminChatSearch by remember { mutableStateOf("") }
    var adminChatList by remember { mutableStateOf(JSONArray()) }
    var selectedAdminChatId by remember { mutableStateOf("") }
    var uiPreset by remember { mutableStateOf("royal_emerald") }
    var malePreset by remember { mutableStateOf("royal_emerald") }
    var femalePreset by remember { mutableStateOf("royal_emerald") }
    var otherGenderPreset by remember { mutableStateOf("royal_emerald") }
    var undisclosedGenderPreset by remember { mutableStateOf("royal_emerald") }
    var genderPresetMenu by remember { mutableStateOf("") }
    var bubbleRadius by remember { mutableFloatStateOf(16f) }
    var messageSpacing by remember { mutableFloatStateOf(5f) }
    var iconVerticalOffset by remember { mutableFloatStateOf(0f) }
    var showSenderName by remember { mutableStateOf(true) }
    var showTimestamps by remember { mutableStateOf(true) }
    var showDeliveryStatus by remember { mutableStateOf(true) }
    var policyPages by remember { mutableStateOf(AdvanceChatPolicyContent.defaults) }
    var policyPageCount by remember { mutableStateOf(AdvanceChatPolicyContent.defaults.size.toString()) }
    var driveStatus by remember { mutableStateOf(JSONObject()) }
    val uriHandler = LocalUriHandler.current
    var moderationVipId by remember { mutableStateOf("") }
    var moderationReason by remember { mutableStateOf("") }
    var moderationNotice by remember { mutableStateOf("") }
    var restrictions by remember { mutableStateOf(JSONArray()) }
    val context = LocalContext.current
    var pendingExport by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val payload = pendingExport
        if (uri != null && payload != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    ?: error("File save nahi ho saki.")
            }.onSuccess { notice = "User metadata export device par save ho gaya." }
                .onFailure { error = it.message ?: "Export file save nahi hui." }
        }
        pendingExport = null
    }

    fun refresh() {
        scope.launch {
            loading = true
            try {
                config = HubApi.adminConfig(baseUrl, token)
                users = HubApi.adminUsers(baseUrl, token)
                analytics = HubApi.adminAnalytics(baseUrl, token)
                restrictions = HubApi.adminRestrictions(baseUrl, token)
                driveStatus = runCatching { HubApi.adminDriveStatus(baseUrl, token) }
                    .getOrElse { JSONObject().put("error", it.message ?: "Drive status unavailable") }
                val sharedUi = HubApi.adminUiConfig(baseUrl, token)
                uiPreset = sharedUi.optString("preset", "royal_emerald")
                val genderDefaults = sharedUi.optJSONObject("genderPresets") ?: JSONObject()
                malePreset = genderDefaults.optString("Male", "royal_emerald")
                femalePreset = genderDefaults.optString("Female", "royal_emerald")
                otherGenderPreset = genderDefaults.optString("Other / Non-binary", "royal_emerald")
                undisclosedGenderPreset = genderDefaults.optString("Prefer not to say", "royal_emerald")
                bubbleRadius = sharedUi.optDouble("bubbleRadius", 16.0).toFloat().coerceIn(10f, 28f)
                messageSpacing = sharedUi.optDouble("messageSpacing", 5.0).toFloat().coerceIn(2f, 16f)
                iconVerticalOffset = sharedUi.optDouble("iconVerticalOffset", 0.0).toFloat().coerceIn(-12f, 12f)
                showSenderName = sharedUi.optBoolean("showSenderName", true)
                showTimestamps = sharedUi.optBoolean("showTimestamps", true)
                showDeliveryStatus = sharedUi.optBoolean("showDeliveryStatus", true)
                val savedPolicy = sharedUi.optJSONArray("advancePolicyPages")
                policyPages = if (savedPolicy != null && savedPolicy.length() in 1..100)
                    (0 until savedPolicy.length()).map { savedPolicy.optString(it) }
                else AdvanceChatPolicyContent.defaults
                policyPageCount = policyPages.size.toString()
                error = ""
            } catch (e: Exception) {
                error = e.message ?: "Admin settings load nahi huin."
            } finally { loading = false }
        }
    }
    LaunchedEffect(adminChatSearch, baseUrl, token) {
        if (baseUrl.isNotBlank() && token.isNotBlank()) {
            kotlinx.coroutines.delay(250)
            runCatching { HubApi.adminChats(baseUrl, token, adminChatSearch) }
                .onSuccess { adminChatList = it }
                .onFailure { error = it.message ?: "VIP chat search load nahi hui." }
        }
    }

    LaunchedEffect(baseUrl, token, vault) {
        refresh()
        if (baseUrl.isNotBlank() && token.isNotBlank()) {
            runCatching {
                val publicKey = MessageCrypto.ensureAdminKeyPair(vault)
                HubApi.adminRegisterChatPublicKey(baseUrl, token, publicKey)
                adminChatLoading = true
                val rows = HubApi.adminChatMessages(baseUrl, token)
                val decoded = mutableListOf<Pair<String, String>>()
                for (i in 0 until rows.length()) {
                    val row = rows.optJSONObject(i) ?: continue
                    val envelope = row.optJSONObject("envelope") ?: continue
                    val receiverIds = row.optJSONArray("receiverVipIds") ?: JSONArray()
                    val receiverText = (0 until receiverIds.length()).map { receiverIds.optString(it) }.joinToString(", ")
                    val time = runCatching {
                        java.time.Instant.parse(row.optString("createdAt")).atZone(java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a", java.util.Locale.getDefault()))
                    }.getOrDefault(row.optString("createdAt"))
                    val plain = runCatching { MessageCrypto.decryptText(vault, "admin", envelope) }
                        .getOrElse { "[Unavailable: message predates Admin key registration or is not wrapped for Admin.]" }
                    val display = if (plain.startsWith("@@SHAHZAD_FILE@@")) {
                        runCatching {
                            val pointer = JSONObject(plain.removePrefix("@@SHAHZAD_FILE@@"))
                            val encrypted = HubApi.downloadFile(baseUrl, token, pointer.getString("fileId"))
                            val media = MessageCrypto.decryptBytes(vault, "admin", JSONObject(String(encrypted, Charsets.UTF_8)))
                            "MEDIA • " + pointer.optString("fileName") + " • " + pointer.optString("mimeType") + " • " + media.size + " bytes (decrypted locally)"
                        }.getOrElse { "[Media unavailable: attachment predates Admin key registration or Admin key envelope is missing.]" }
                    } else plain
                    decoded += ("Chat ID: " + row.optString("chatId") + " • Sender VIP ID: " + row.optString("senderVipId") + " • Receiver VIP ID: " + receiverText + " • " + time to display)
                }
                adminChatMessages = decoded
                error = ""
            }.onFailure { error = it.message ?: "Admin chat messages decrypt nahi ho sake." }
                .also { adminChatLoading = false }
        }
    }

    LaunchedEffect(baseUrl, token, vault) {
        if (baseUrl.isBlank() || token.isBlank()) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(20_000)
            runCatching { fetchAdminReviewMessages(baseUrl, token, vault) }
                .onSuccess { adminChatMessages = it }
                .onFailure { error = it.message ?: "Admin message refresh failed." }
        }
    }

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
    fun saveUiConfig() {
        scope.launch {
            saving = true
            try {
                val result = HubApi.updateAdminUiConfig(baseUrl, token,
                    JSONObject().put("preset", uiPreset)
                        .put("genderPresets", JSONObject()
                            .put("Male", malePreset)
                            .put("Female", femalePreset)
                            .put("Other / Non-binary", otherGenderPreset)
                            .put("Prefer not to say", undisclosedGenderPreset))
                        .put("bubbleRadius", bubbleRadius.toInt())
                         .put("messageSpacing", messageSpacing.toInt()).put("iconVerticalOffset", iconVerticalOffset.toInt()).put("showSenderName", showSenderName)
                        .put("showTimestamps", showTimestamps).put("showDeliveryStatus", showDeliveryStatus))
                notice = if (result.optBoolean("saved")) "Live UI settings D1 mein sync ho gayin." else "UI settings save confirm nahi hui."
                error = ""
            } catch (e: Exception) { error = e.message ?: "UI settings save nahi huin." }
            finally { saving = false }
        }
    }

    fun moderate(action: String) {
        scope.launch {
            saving = true
            try {
                HubApi.adminModeration(baseUrl, token, action, moderationVipId, moderationReason, 24)
                restrictions = HubApi.adminRestrictions(baseUrl, token)
                moderationNotice = when (action) {
                    "warn" -> "Warning record saved."
                    "ban" -> "VIP messaging 24 hours ke liye blocked."
                    else -> "Active ban removed."
                }
                moderationReason = ""
                error = ""
            } catch (e: Exception) { error = e.message ?: "Moderation action save nahi hui." }
            finally { saving = false }
        }
    }

    val featureRows = listOf(
        "chat_messages" to "Chat / Messages",
        "chat_groups" to "Groups",
        "channels" to "Channels",
        "chat_read_receipts" to "Read receipts",
        "chat_presence" to "Online / typing status",
        "chat_pin" to "Pin chats",
        "chat_mute" to "Mute notifications",
        "chat_star" to "Star / save messages",
        "chat_disappearing" to "Disappearing messages",
        "chat_lock" to "Chat lock",
        "chat_blocking" to "VIP ID blocking",
        "chat_reports" to "VIP ID reports",
        "chat_link_safety" to "Link safety warnings",
        "chat_ai_tools" to "Gemini chat tools",
        "videos_send" to "Videos Send",
        "audio_voice_send" to "Audio / Voice Send",
        "files_attachments" to "Files / Attachments",
        "statuses" to "Statuses",
        "app_issue" to "App Issue Reports",
        "wallpapers" to "VIP Wallpapers"
    )

    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().onGloballyPositioned { scrollContainerTop = it.positionInRoot().y.toInt() }
            .heightIn(max = 680.dp).verticalScroll(adminScrollState).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                adminSections.forEachIndexed { index, section ->
                    val sectionColors = listOf(0xFF176B87,0xFF8A4F00,0xFF176B45,0xFF5B4B9A,0xFF9A3F66,
                        0xFF176A78,0xFF9B3D32,0xFF476A36,0xFF7652A3,0xFF8A5A24,0xFF3C647D,0xFF72503A,0xFF375F67)
                    Surface(
                        modifier = Modifier.clickable { jumpToAdminSection(section.first) },
                        shape = RoundedCornerShape(18.dp),
                        color = androidx.compose.ui.graphics.Color(sectionColors[index])
                    ) {
                        Text(section.second, Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            color = androidx.compose.ui.graphics.Color.White, fontSize = 10.sp,
                            fontWeight = if (activeAdminSection == section.first) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
            Text("ADMIN CONTROL CENTER", Modifier.onGloballyPositioned {
                sectionOffsets["overview"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value
            }, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("104 tools aur user features ki settings D1 app_settings mein sync hoti hain.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("ENCRYPTED MEDIA STORAGE", Modifier.onGloballyPositioned { sectionOffsets["media"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    val driveConnected = driveStatus.optBoolean("connected", false)
                    Text(
                        when {
                            driveConnected -> "Google Drive: Connected • encrypted attachments can use cloud storage."
                            driveStatus.optString("error").isNotBlank() -> "Google Drive status error: " + driveStatus.optString("error")
                            driveStatus.optBoolean("oauthConfigured", false) -> "Google Drive credentials configured, but Admin authorization is not connected."
                            else -> "Google Drive OAuth configuration is incomplete."
                        },
                        fontSize = 11.sp,
                        color = if (driveConnected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !saving && !loading && !driveConnected,
                            onClick = {
                                scope.launch {
                                    saving = true
                                    try {
                                        val authorizationUrl = HubApi.adminDriveConnect(baseUrl, token)
                                        uriHandler.openUri(authorizationUrl)
                                        notice = "Google authorization browser mein open ho gaya. Consent complete kar ke yahan Refresh status dabayein."
                                        error = ""
                                    } catch (e: Exception) {
                                        error = e.message ?: "Google Drive connection start nahi ho saka."
                                    } finally { saving = false }
                                }
                            }
                        ) { Text(if (driveConnected) "Drive Connected" else "Connect Google Drive") }
                        TextButton(
                            enabled = !saving,
                            onClick = {
                                scope.launch {
                                    driveStatus = runCatching { HubApi.adminDriveStatus(baseUrl, token) }
                                        .getOrElse { JSONObject().put("error", it.message ?: "Drive status unavailable") }
                                }
                            }
                        ) { Text("Refresh status") }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("All Agent AI Tools", Modifier.onGloballyPositioned { sectionOffsets["agent"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.SemiBold)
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
            Text("User Features", Modifier.onGloballyPositioned { sectionOffsets["features"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold)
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
            Text("Individual tool controls are hidden here to keep the Admin panel focused.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)

            HorizontalDivider()
            Text("ADMIN MESSAGE REVIEW", Modifier.onGloballyPositioned { sectionOffsets["chat"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Messages ke encrypted envelopes Worker se aate hain aur isi authorized Admin device ki SecureVault private key se locally decrypt hote hain. Worker ko plaintext private key nahi milti; message access audit hota hai.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = adminChatSearch, onValueChange = { adminChatSearch = it.take(80); selectedAdminChatId = "" },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Global search: VIP ID, name, chat ID or message text") }
            )
            Text("MATCHING VIP CHATS • ${adminChatList.length()}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Column(Modifier.fillMaxWidth().heightIn(max = 170.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (index in 0 until adminChatList.length()) {
                    val chat = adminChatList.optJSONObject(index) ?: continue
                    val members = chat.optJSONArray("members") ?: JSONArray()
                    val memberLabels = (0 until members.length()).mapNotNull { members.optJSONObject(it)?.let { m -> m.optString("displayName") + " • " + m.optString("userId") } }.joinToString(" | ")
                    TextButton(onClick = { selectedAdminChatId = chat.optString("chatId") },
                        modifier = Modifier.fillMaxWidth()) {
                        Text((if (selectedAdminChatId == chat.optString("chatId")) "✓ " else "") +
                            chat.optString("chatName", "VIP Chat") + " • " + chat.optInt("messageCount") + " messages\n" + memberLabels,
                            fontSize = 10.sp)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Decrypted messages: " + adminChatMessages.size, Modifier.weight(1f), fontSize = 12.sp)
                TextButton(onClick = {
                    scope.launch {
                        adminChatLoading = true
                        try {
                            val publicKey = MessageCrypto.ensureAdminKeyPair(vault)
                            HubApi.adminRegisterChatPublicKey(baseUrl, token, publicKey)
                            val rows = HubApi.adminChatMessages(baseUrl, token)
                            val decoded = mutableListOf<Pair<String, String>>()
                            for (i in 0 until rows.length()) {
                                val row = rows.optJSONObject(i) ?: continue
                                val envelope = row.optJSONObject("envelope") ?: continue
                                val receiverIds = row.optJSONArray("receiverVipIds") ?: JSONArray()
                                val receiverText = (0 until receiverIds.length()).map { receiverIds.optString(it) }.joinToString(", ")
                                val time = runCatching { java.time.Instant.parse(row.optString("createdAt")).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a", java.util.Locale.getDefault())) }.getOrDefault(row.optString("createdAt"))
                                val plain = runCatching { MessageCrypto.decryptText(vault, "admin", envelope) }
                                    .getOrElse { "[Unavailable: message predates Admin key registration or is not wrapped for Admin.]" }
                                val display = if (plain.startsWith("@@SHAHZAD_FILE@@")) {
                                    runCatching {
                                        val pointer = JSONObject(plain.removePrefix("@@SHAHZAD_FILE@@"))
                                        val encrypted = HubApi.downloadFile(baseUrl, token, pointer.getString("fileId"))
                                        val media = MessageCrypto.decryptBytes(vault, "admin", JSONObject(String(encrypted, Charsets.UTF_8)))
                                        "MEDIA • " + pointer.optString("fileName") + " • " + pointer.optString("mimeType") + " • " + media.size + " bytes (decrypted locally)"
                                    }.getOrElse { "[Media unavailable: attachment predates Admin key registration or Admin key envelope is missing.]" }
                                } else plain
                                decoded += ("Sender VIP ID: " + row.optString("senderVipId") + " • Receiver VIP ID: " + receiverText + " • " + time to display)
                            }
                            adminChatMessages = decoded
                            error = ""
                        } catch (e: Exception) { error = e.message ?: "Message review failed." }
                        finally { adminChatLoading = false }
                    }
                }) { Text("Refresh messages") }
            }
            if (adminChatLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                adminChatMessages.filter { (metadata, content) ->
                    (selectedAdminChatId.isBlank() || metadata.contains("Chat ID: $selectedAdminChatId")) &&
                        (adminChatSearch.isBlank() || metadata.contains(adminChatSearch, true) || content.contains(adminChatSearch, true))
                }.forEach { (metadata, content) ->
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(metadata, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            Text(content, fontSize = 12.sp)
                        }
                    }
                }
            }
            HorizontalDivider()
            HorizontalDivider()
            Text("ADMIN LIVE UI & THEME CONTROL", Modifier.onGloballyPositioned { sectionOffsets["ui"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Shared controls Worker/D1 mein save hotay hain. Clients config refresh par apply karte hain.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val availablePresets = listOf("royal_emerald" to "Royal Emerald", "midnight_blue" to "Midnight Blue",
                "champagne" to "Champagne Gold", "light_pearl" to "Light Pearl")
            Text("SIGNUP GENDER DEFAULTS • Admin har category ka preset choose kar sakta hai. Users apni theme override kar sakte hain.",
                fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
            listOf(
                "Male" to malePreset,
                "Female" to femalePreset,
                "Other / Non-binary" to otherGenderPreset,
                "Prefer not to say" to undisclosedGenderPreset
            ).forEach { (genderLabel, selectedPreset) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(genderLabel, Modifier.weight(1f), fontSize = 11.sp)
                    Box {
                        TextButton(onClick = { genderPresetMenu = genderLabel }) {
                            Text(availablePresets.firstOrNull { it.first == selectedPreset }?.second ?: "Royal Emerald")
                        }
                        DropdownMenu(expanded = genderPresetMenu == genderLabel,
                            onDismissRequest = { genderPresetMenu = "" }) {
                            availablePresets.forEach { (value, label) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = {
                                    when (genderLabel) {
                                        "Male" -> malePreset = value
                                        "Female" -> femalePreset = value
                                        "Other / Non-binary" -> otherGenderPreset = value
                                        else -> undisclosedGenderPreset = value
                                    }
                                    genderPresetMenu = ""
                                })
                            }
                        }
                    }
                }
            }
            Text("Global fallback preset", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf("royal_emerald" to "Royal Emerald", "midnight_blue" to "Midnight Blue",
                "champagne" to "Champagne Gold", "light_pearl" to "Light Pearl").forEach { (value, label) ->
                Row(Modifier.fillMaxWidth().clickable { uiPreset = value }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = uiPreset == value, onClick = { uiPreset = value })
                    Text(label, fontSize = 12.sp)
                }
            }
            Text("Bubble corner radius: ${bubbleRadius.toInt()} dp", fontSize = 11.sp)
            Slider(value = bubbleRadius, onValueChange = { bubbleRadius = it }, valueRange = 10f..28f)
            Text("Message spacing: ${messageSpacing.toInt()} dp", fontSize = 11.sp)
            Slider(value = messageSpacing, onValueChange = { messageSpacing = it }, valueRange = 2f..16f)
            Text("Chat icon vertical alignment: ${iconVerticalOffset.toInt()} dp", fontSize = 11.sp)
            Slider(value = iconVerticalOffset, onValueChange = { iconVerticalOffset = it }, valueRange = -12f..12f)
            listOf(
                "Sender names" to showSenderName,
                "Timestamps" to showTimestamps,
                "Delivery status" to showDeliveryStatus
            ).forEach { (label, enabled) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), fontSize = 12.sp)
                    Switch(checked = enabled, onCheckedChange = {
                        when (label) {
                            "Sender names" -> showSenderName = it
                            "Timestamps" -> showTimestamps = it
                            else -> showDeliveryStatus = it
                        }
                    })
                }
            }
            Button(onClick = { saveUiConfig() }, enabled = !saving && !loading, modifier = Modifier.fillMaxWidth()) {
                Text("Save & Sync Live UI")
            }
            HorizontalDivider()
            Text("ADVANCE CHAT POLICY BUILDER",
                Modifier.onGloballyPositioned { sectionOffsets["policy"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value },
                fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Policy ke pages 1 se 100 tak set karein. Har page ka text edit karke publish karein; published pages user ke consent form mein load honge.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = policyPageCount,
                onValueChange = { policyPageCount = it.filter(Char::isDigit).take(3) },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Policy page count (1–100)") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
            )
            OutlinedButton(onClick = {
                val count = policyPageCount.toIntOrNull()?.coerceIn(1, 100) ?: policyPages.size
                policyPages = if (count > policyPages.size)
                    policyPages + (policyPages.size until count).map { "Page ${it + 1}\\nAdd your policy text here." }
                else policyPages.take(count)
                policyPageCount = policyPages.size.toString()
            }, modifier = Modifier.fillMaxWidth()) { Text("Apply page count") }
            policyPages.forEachIndexed { index, pageText ->
                OutlinedTextField(
                    value = pageText,
                    onValueChange = { updated -> policyPages = policyPages.toMutableList().also { it[index] = updated } },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3, maxLines = 10,
                    label = { Text("Policy page ${index + 1}") }
                )
            }
            Button(
                onClick = {
                    scope.launch {
                        saving = true
                        try {
                            val pageArray = JSONArray()
                            policyPages.take(100).forEach { pageArray.put(it.take(12000)) }
                            val result = HubApi.updateAdminUiConfig(baseUrl, token, JSONObject().put("advancePolicyPages", pageArray))
                            if (result.optBoolean("saved")) notice = "Policy published to the user consent form. ${policyPages.size} pages live."
                            else error = "Policy publish confirm nahi hua."
                        } catch (e: Exception) { error = e.message ?: "Policy publish nahi hui." }
                        finally { saving = false }
                    }
                },
                enabled = !saving && !loading && policyPages.isNotEmpty() && policyPages.size <= 100,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (saving) "Publishing…" else "Publish Policy to User Consent Form") }
            HorizontalDivider()
            Text("VIP WARNING & BAN CONTROL", Modifier.onGloballyPositioned { sectionOffsets["moderation"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            OutlinedTextField(moderationVipId, { moderationVipId = it.filter(Char::isDigit).take(7) },
                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Target 7-digit VIP ID") })
            OutlinedTextField(moderationReason, { moderationReason = it.take(500) },
                modifier = Modifier.fillMaxWidth(), minLines = 2, label = { Text("Reason (minimum 3 characters)") })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { moderate("warn") },
                    enabled = !saving && moderationVipId.length == 7 && moderationReason.trim().length >= 3,
                    modifier = Modifier.weight(1f)) { Text("Warn") }
                Button(onClick = { moderate("ban") },
                    enabled = !saving && moderationVipId.length == 7 && moderationReason.trim().length >= 3,
                    modifier = Modifier.weight(1f)) { Text("24h Ban") }
                TextButton(onClick = { moderate("unban") },
                    enabled = !saving && moderationVipId.length == 7 && moderationReason.trim().length >= 3,
                    modifier = Modifier.weight(1f)) { Text("Unban") }
            }
            if (moderationNotice.isNotBlank()) Text(moderationNotice, color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
            Text("Recent moderation records: ${restrictions.length()}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.fillMaxWidth().heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
                for (i in 0 until restrictions.length()) {
                    val row = restrictions.optJSONObject(i) ?: continue
                    Text("${row.optString("type")} • ${row.optString("userId")} • ${row.optString("reason")} • expires ${row.optString("expiresAt")}",
                        fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
            Text("OPTIONAL INTEGRATIONS • HONEST STATUS", Modifier.onGloballyPositioned { sectionOffsets["integrations"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("FCM push delivery: NOT CONFIGURED — token registration API is ready; Firebase project/service credentials and Android messaging SDK are still required.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("WebRTC audio/video: UNVERIFIED — signaling, STUN/TURN and call-relay deployment are required.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Voice: Android device TextToSpeech is available. Edge Neural voice provider is not connected.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Translation: manual translation is available; real-time automatic translation remains a placeholder. Decoy PIN supports a separate local dummy workspace with sample or blank mode.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Text("LIVE USAGE ANALYTICS", Modifier.onGloballyPositioned { sectionOffsets["analytics"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Aggregate counts directly from D1 • Active VIP IDs = last 24 hours", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val chartRows = listOf(
                "Text messages" to analytics.optInt("textMessages"),
                "Photo / Video uploads" to analytics.optInt("mediaUploads"),
                "Statuses" to analytics.optInt("statuses"),
                "AI tool uses" to analytics.optInt("aiToolUses"),
                "Active VIP IDs (24h)" to analytics.optInt("activeVipIds24h")
            )
            val chartMax = (chartRows.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
            chartRows.forEach { (label, count) ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), fontSize = 11.sp)
                        Text(count.toString(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(progress = { (count.toFloat() / chartMax).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
            }
            Text("Updated: " + analytics.optString("generatedAt", "Not loaded"), fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Text("SAFETY MONITOR", Modifier.onGloballyPositioned { sectionOffsets["safety"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Registered users aur activity metadata. Admin content review disclosed consent aur audit ke mutabiq hota hai.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Registered users: ${users.length()}", Modifier.weight(1f), fontSize = 12.sp)
                TextButton(onClick = { refresh() }) { Text("Refresh") }
            }

            Text("BACKUP & DATA EXPORT", Modifier.onGloballyPositioned { sectionOffsets["export"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text("Har user ki chat history uske apne phone par encrypted local storage mein save hoti hai. Admin export sirf account aur activity metadata deta hai—private message text, keys ya file contents nahi.", 
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = {
                    scope.launch {
                        saving = true
                        try {
                            val export = HubApi.adminExport(baseUrl, token)
                            pendingExport = export.toString(2)
                            exportLauncher.launch("Shahzad-premium-users-metadata-${System.currentTimeMillis()}.json")
                            error = ""
                        } catch (e: Exception) {
                            error = e.message ?: "Export tayyar nahi hua."
                        } finally { saving = false }
                    }
                },
                enabled = !saving && !loading,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Export to this device") }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        saving = true
                        try {
                            val result = HubApi.adminExportToDrive(baseUrl, token)
                            notice = if (result.optBoolean("saved")) "Encrypted metadata backup Google Drive mein save ho gaya." else "Drive backup confirm nahi hua."
                            error = ""
                        } catch (e: Exception) {
                            error = e.message ?: "Drive backup nahi ho saka. Admin Google Drive connection check karein."
                        } finally { saving = false }
                    }
                },
                enabled = !saving && !loading,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Optional: Encrypted backup to Google Drive") }
            Text("USER DIRECTORY & ACCOUNT DETAILS", Modifier.onGloballyPositioned { sectionOffsets["users"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Column(
                Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                for (i in 0 until users.length()) {
                    val row = users.optJSONObject(i) ?: continue
                    val id = row.optString("userId")
                    val displayName = row.optString("displayName", "User")
                    if (adminChatSearch.isNotBlank() &&
                        !id.contains(adminChatSearch, true) &&
                        !displayName.contains(adminChatSearch, true)) continue
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable {
                            selectedUser = id
                            activity = null
                            selectedUserMessages = emptyList()
                            selectedUserLoading = true
                            selectedUserLoadError = ""
                            scope.launch {
                                // Load account activity and message envelopes independently. A failure
                                // in the metadata endpoint must never prevent chat history from loading.
                                val activityResult = runCatching { HubApi.adminUserActivity(baseUrl, token, id) }
                                val messagesResult = runCatching { fetchAdminReviewMessages(baseUrl, token, vault, id) }
                                activity = activityResult.getOrNull() ?: JSONObject()
                                selectedUserMessages = messagesResult.getOrDefault(emptyList())
                                selectedUserLoadError = messagesResult.exceptionOrNull()?.message
                                    ?: activityResult.exceptionOrNull()?.message.orEmpty()
                                selectedUserLoading = false
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selectedUser == id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(Modifier.padding(9.dp)) {
                            Text(row.optString("displayName", "User") + " • " + id, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("Gender: " + row.optString("gender", "Prefer not to say"), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Created: ${row.optString("createdAt")} • Last seen: ${row.optString("lastSeen", "Unknown")}",
                                fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            activity?.let { data ->
                Text("SELECTED USER CHAT HISTORY", Modifier.onGloballyPositioned { sectionOffsets["history"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
                Text("User chat history • ${selectedUserMessages.size} loaded messages", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                if (selectedUserLoading) Text("Loading this user's messages…", fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
                if (selectedUserLoadError.isNotBlank()) Text("History status: $selectedUserLoadError", fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                Text("History loads in 200-message pages, up to 10,000 newest messages per selected user. Decryption stays on this authorized Admin device; messages not wrapped for the Admin key remain unavailable.",
                    fontSize = 10.sp, color = MaterialTheme.colorScheme.secondary)
                Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    selectedUserMessages.filter { (meta, body) ->
                        adminChatSearch.isBlank() || meta.contains(adminChatSearch, true) || body.contains(adminChatSearch, true)
                    }.forEach { (meta, body) ->
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(9.dp)) {
                            Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(meta, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                                Text(body, fontSize = 11.sp)
                            }
                        }
                    }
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
