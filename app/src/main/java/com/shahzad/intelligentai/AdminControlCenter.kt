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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.delay


private data class PolicyEditorPage(val id: String, val title: String, val content: String)

@Composable
private fun AdminPolicyEditor(baseUrl: String, token: String, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val starter = remember {
        listOf(
            "Purpose and scope" to "This policy explains how Shahzad premium's Advance Chat features are intended to work. This is an editable starter draft, not legal advice. Admin must review it for the actual deployed service before publishing.",
            "Information we collect" to "The service may process account identifiers, display names, profile settings, contacts, message envelopes, media metadata, device/session information and security events needed to operate the service.",
            "Account security" to "Users are responsible for protecting their password and device. Use a unique password, keep the app updated and report suspected account compromise.",
            "Messages and encryption" to "Messages are encrypted on the sending device and stored or relayed as encrypted envelopes. Authorized recipient devices decrypt messages locally. The Admin review key may decrypt eligible messages on an authorized Admin device; therefore this service must not be described as Admin-inaccessible end-to-end encryption.",
            "Admin access and audit" to "Authorized Admin functions may expose eligible account records, reports, message content available to the Admin key and operational metadata for moderation and security. Admin access is expected to be restricted and audit logged.",
            "Media and attachments" to "Images, videos, audio and documents may be stored as encrypted files with related metadata. Users should confirm the recipient and audience before sharing a file.",
            "Contacts and groups" to "Contact and group membership information is used to deliver conversations and manage access. Group members may see content shared in their group.",
            "Statuses and visibility" to "Status visibility depends on the selected audience settings. A recipient may still capture or copy content while it is visible.",
            "Red Room expiry" to "Red Rooms are temporary chat spaces. Their expiry is enforced by the server; after expiry, access and message operations should be rejected. Users should not treat temporary rooms as a secure way to avoid lawful reporting.",
            "Safety and moderation" to "The service may process reports, abuse signals and moderation records to protect users and enforce platform rules. Do not use the service for threats, harassment, fraud or illegal activity.",
            "Google Drive storage" to "Where configured, Google Drive may be used for encrypted attachment storage and backup-related operations. Google authorization is managed through the configured OAuth connection.",
            "Retention and deletion" to "Some records may be retained for service operation, security, backups or legal obligations. Retention periods must be confirmed against the actual Worker and storage configuration before publishing.",
            "Third-party services" to "The app may connect to infrastructure and providers such as Cloudflare, Google Drive and configured AI providers. Their own terms and privacy notices may also apply.",
            "User choices and responsibilities" to "Users should avoid sending passwords, verification codes, financial secrets or other highly sensitive information. Review sharing settings and sign out on shared devices.",
            "Policy updates and contact" to "The Admin may update and publish policy versions. Users should review material changes. Add a verified support contact and applicable legal details here before publishing."
        ).mapIndexed { index, pair -> PolicyEditorPage("policy-page-${index+1}", pair.first, pair.second) }
    }
    var pages by remember { mutableStateOf(starter) }
    var loaded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Loading policy draft…") }
    var publishedVersion by remember { mutableIntStateOf(0) }
    var pageToDelete by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(baseUrl, token) {
        if (baseUrl.isBlank() || token.isBlank()) { status = "Admin session required."; return@LaunchedEffect }
        runCatching { HubApi.adminPolicy(baseUrl, token) }
            .onSuccess { response ->
                val draft = response.optJSONObject("draft") ?: JSONObject()
                val rows = draft.optJSONArray("pages")
                if (rows != null && rows.length() > 0) {
                    pages = (0 until rows.length()).mapNotNull { index ->
                        rows.optJSONObject(index)?.let { PolicyEditorPage(it.optString("id"), it.optString("title"), it.optString("content")) }
                    }.ifEmpty { starter }
                } else pages = starter
                publishedVersion = response.optJSONObject("published")?.optInt("version", 0) ?: 0
                status = if (rows == null || rows.length() == 0) "Starter draft loaded • review before publishing" else "Draft loaded"
                loaded = true
            }
            .onFailure { status = "Policy load failed: ${it.message ?: "unknown error"}" }
    }

    LaunchedEffect(pages, loaded) {
        if (!loaded) return@LaunchedEffect
        kotlinx.coroutines.delay(800)
        saving = true
        val json = JSONArray()
        pages.forEach { json.put(JSONObject().put("id", it.id).put("title", it.title).put("content", it.content)) }
        runCatching { HubApi.saveAdminPolicyDraft(baseUrl, token, json) }
            .onSuccess { status = "Draft automatically saved • ${pages.size} pages" }
            .onFailure { status = "Autosave failed: ${it.message ?: "check connection"}" }
        saving = false
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("PRIVACY POLICY EDITOR", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text("15-page editable starter policy. Draft changes autosave to Worker/D1. Review every statement and add verified contact/legal details before publishing.",
            fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Published version: ${if (publishedVersion > 0) publishedVersion else "Not published"} • ${if (saving) "Saving…" else status}",
            fontSize = 10.sp, color = if (status.contains("failed", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                pages = pages + PolicyEditorPage("policy-page-${System.currentTimeMillis()}", "New policy page", "Write the policy content here.")
            }) { Text("Add page") }
            Button(enabled = loaded && !saving && pages.isNotEmpty(), onClick = {
                scope.launch {
                    saving = true
                    runCatching {
                        val json = JSONArray()
                        pages.forEach { json.put(JSONObject().put("id", it.id).put("title", it.title).put("content", it.content)) }
                        HubApi.saveAdminPolicyDraft(baseUrl, token, json)
                        HubApi.publishAdminPolicy(baseUrl, token)
                    }.onSuccess { response ->
                        publishedVersion = response.optJSONObject("policy")?.optInt("version", publishedVersion + 1) ?: publishedVersion + 1
                        status = "Published version ${publishedVersion}"
                    }.onFailure { status = "Publish failed: ${it.message ?: "unknown error"}" }
                    saving = false
                }
            }) { Text("Publish policy") }
        }
        pages.forEachIndexed { index, page ->
            Card(shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Page ${index+1}", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        TextButton(onClick = { pageToDelete = page.id }, enabled = pages.size > 15) { Text("Delete") }
                    }
                    OutlinedTextField(value = page.title, onValueChange = { value ->
                        pages = pages.toMutableList().also { it[index] = page.copy(title = value) }
                    }, modifier = Modifier.fillMaxWidth(), label = { Text("Page title") }, singleLine = true)
                    OutlinedTextField(value = page.content, onValueChange = { value ->
                        pages = pages.toMutableList().also { it[index] = page.copy(content = value) }
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp), label = { Text("Policy content") })
                }
            }
        }
        if (pageToDelete != null) {
            AlertDialog(onDismissRequest = { pageToDelete = null },
                title = { Text("Delete policy page?") },
                text = { Text("This page will be removed from the draft.") },
                confirmButton = { TextButton(onClick = {
                    pages = pages.filterNot { it.id == pageToDelete }
                    pageToDelete = null
                }) { Text("Delete") } },
                dismissButton = { TextButton(onClick = { pageToDelete = null }) { Text("Cancel") } })
        }
    }
}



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
        "moderation" to "Moderation",
        "integrations" to "Integrations",
        "analytics" to "Analytics",
        "safety" to "Safety",
        "export" to "Backup / Export",
        "users" to "User Directory",
        "history" to "User Chat History",
        "policy" to "Privacy Policy"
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
    var screenshotProtectionEnabled by remember { mutableStateOf(true) }
    var driveStatus by remember { mutableStateOf(JSONObject()) }
    var aiProviderStatus by remember { mutableStateOf(JSONObject()) }
    var geminiKeyInput by remember { mutableStateOf("") }
    var groqKeyInput by remember { mutableStateOf("") }
    var clearGeminiKey by remember { mutableStateOf(false) }
    var clearGroqKey by remember { mutableStateOf(false) }
    var geminiModelInput by remember { mutableStateOf("gemini-3.5-flash-lite") }
    var groqModelInput by remember { mutableStateOf("openai/gpt-oss-120b") }
    var cloudflareModelInput by remember { mutableStateOf("@cf/meta/llama-3.3-70b-instruct-fp8-fast") }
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
                aiProviderStatus = runCatching { HubApi.adminAiProviders(baseUrl, token) }
                    .getOrElse { JSONObject().put("error", it.message ?: "AI provider status unavailable") }
                val providerRows = aiProviderStatus.optJSONObject("providers") ?: JSONObject()
                geminiModelInput = providerRows.optJSONObject("gemini")?.optString("model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
                groqModelInput = providerRows.optJSONObject("groq")?.optString("model", "openai/gpt-oss-120b") ?: "openai/gpt-oss-120b"
                cloudflareModelInput = providerRows.optJSONObject("cloudflare")?.optString("model", "@cf/meta/llama-3.3-70b-instruct-fp8-fast") ?: "@cf/meta/llama-3.3-70b-instruct-fp8-fast"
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
                screenshotProtectionEnabled = sharedUi.optBoolean("screenshotProtectionEnabled", true)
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
                        .put("showTimestamps", showTimestamps).put("showDeliveryStatus", showDeliveryStatus)
                        .put("screenshotProtectionEnabled", screenshotProtectionEnabled))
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
                        0xFF176A78,0xFF9B3D32,0xFF476A36,0xFF7652A3,0xFF8A5A24,0xFF3C647D,0xFF72503A,0xFF375F67,0xFF176B87)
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
            AdminPolicyEditor(baseUrl, token, Modifier.onGloballyPositioned { sectionOffsets["policy"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value })
            HorizontalDivider()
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
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("AI PROVIDER MANAGEMENT", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("Priority: Gemini → Groq → Cloudflare Workers AI. API keys server-side AES-GCM encrypted D1 mein save hoti hain; keys dobara display nahi hotin aur APK mein nahi bheji jatin.",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val providerRows = aiProviderStatus.optJSONObject("providers") ?: JSONObject()
                    val geminiReady = providerRows.optJSONObject("gemini")?.optBoolean("configured", false) == true
                    val groqReady = providerRows.optJSONObject("groq")?.optBoolean("configured", false) == true
                    val cloudflareReady = providerRows.optJSONObject("cloudflare")?.optBoolean("configured", false) == true
                    Text("Gemini: " + if (geminiReady) "Configured" else "Not Set", fontSize = 11.sp,
                        color = if (geminiReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
                    OutlinedTextField(geminiKeyInput, { geminiKeyInput = it.take(512) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Gemini API key (leave blank to keep saved key)") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation())
                    OutlinedTextField(geminiModelInput, { geminiModelInput = it.take(128) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Gemini model ID") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = clearGeminiKey, onCheckedChange = { clearGeminiKey = it })
                        Text("Remove saved Gemini key", fontSize = 11.sp)
                    }
                    Text("Groq: " + if (groqReady) "Configured" else "Not Set", fontSize = 11.sp,
                        color = if (groqReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
                    OutlinedTextField(groqKeyInput, { groqKeyInput = it.take(512) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Groq API key (leave blank to keep saved key)") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation())
                    OutlinedTextField(groqModelInput, { groqModelInput = it.take(128) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Groq model ID") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = clearGroqKey, onCheckedChange = { clearGroqKey = it })
                        Text("Remove saved Groq key", fontSize = 11.sp)
                    }
                    Text("Cloudflare Workers AI: " + if (cloudflareReady) "Binding Ready • runtime test pending" else "Not Set • AI binding missing",
                        fontSize = 11.sp, color = if (cloudflareReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
                    OutlinedTextField(cloudflareModelInput, { cloudflareModelInput = it.take(128) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Cloudflare AI model ID") }, singleLine = true)
                    if (aiProviderStatus.optString("error").isNotBlank()) Text(aiProviderStatus.optString("error"), color = MaterialTheme.colorScheme.error, fontSize = 10.sp)
                    Button(enabled = !saving && !loading, onClick = {
                        scope.launch {
                            saving = true
                            try {
                                val changes = JSONObject()
                                    .put("geminiApiKey", geminiKeyInput.trim())
                                    .put("groqApiKey", groqKeyInput.trim())
                                    .put("clearGemini", clearGeminiKey)
                                    .put("clearGroq", clearGroqKey)
                                    .put("geminiModel", geminiModelInput.trim())
                                    .put("groqModel", groqModelInput.trim())
                                    .put("cloudflareModel", cloudflareModelInput.trim())
                                HubApi.updateAdminAiProviders(baseUrl, token, changes)
                                geminiKeyInput = ""
                                groqKeyInput = ""
                                clearGeminiKey = false
                                clearGroqKey = false
                                aiProviderStatus = HubApi.adminAiProviders(baseUrl, token)
                                notice = "AI provider settings securely saved. Keys are not returned by the server."
                                error = ""
                            } catch (e: Exception) { error = e.message ?: "AI provider settings save nahi huin." }
                            finally { saving = false }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Save AI Provider Settings") }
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
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Red Room screenshot protection", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Text(if (screenshotProtectionEnabled) "ON • Android FLAG_SECURE enabled app-wide" else "OFF • screenshots and screen recording may be allowed",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = screenshotProtectionEnabled, onCheckedChange = {
                    screenshotProtectionEnabled = it
                    saveUiConfig()
                })
            }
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
