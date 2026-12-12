package com.shahzad.intelligentai

import android.app.Activity
import android.content.ContextWrapper
import android.view.WindowManager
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.delay


private data class PolicyEditorPage(val id: String, val title: String, val content: String)

@Composable
private fun AdminPolicyEditor(vault: SecureVault, baseUrl: String, token: String, onTokenRefreshed: (String) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val policySaveMutex = remember { kotlinx.coroutines.sync.Mutex() }
    var activeToken by remember(baseUrl, token) { mutableStateOf(token) }
    var showReauth by remember { mutableStateOf(false) }
    var adminCode by remember { mutableStateOf("") }
    var reauthBusy by remember { mutableStateOf(false) }
    val starter = remember {
        listOf(
            "Purpose and scope" to "This policy explains how Shahzad premium and its enabled services are intended to work. This is an editable starter draft, not legal advice. Admin must review it against the actual deployed service before publishing.",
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
    var publishedAt by remember { mutableStateOf("") }
    var pageToDelete by remember { mutableStateOf<String?>(null) }
    var confirmDeletePolicy by remember { mutableStateOf(false) }

    LaunchedEffect(baseUrl, activeToken) {
        if (baseUrl.isBlank() || activeToken.isBlank()) { status = "Admin session required."; showReauth = true; return@LaunchedEffect }
        runCatching { HubApi.adminPolicy(baseUrl, activeToken) }
            .onSuccess { response ->
                val draft = response.optJSONObject("draft") ?: JSONObject()
                val published = response.optJSONObject("published") ?: JSONObject()
                val draftRows = draft.optJSONArray("pages")
                val publishedRows = published.optJSONArray("pages")
                val hasDraft = draftRows != null && draftRows.length() > 0
                val rows = if (hasDraft) draftRows else publishedRows
                if (rows != null && rows.length() > 0) {
                    pages = (0 until rows.length()).mapNotNull { index ->
                        rows.optJSONObject(index)?.let { PolicyEditorPage(it.optString("id"), it.optString("title"), it.optString("content")) }
                    }.ifEmpty { starter }
                } else pages = starter
                publishedVersion = published.optInt("version", 0)
                publishedAt = published.optString("publishedAt").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
                status = when {
                    hasDraft -> "Draft loaded"
                    publishedRows != null && publishedRows.length() > 0 -> "Published policy loaded for editing"
                    else -> "Starter draft loaded • review before publishing"
                }
                loaded = true
            }
            .onFailure { failure ->
                status = "Policy load failed: ${failure.message ?: "unknown error"}"
                if ((failure as? HubApiException)?.statusCode == 401) showReauth = true
            }
    }

    suspend fun persistDraft(manual: Boolean) {
        policySaveMutex.lock()
        try {
            if (!loaded) return
            saving = true
            val snapshot = pages.toList()
            val json = JSONArray()
            snapshot.forEach { json.put(JSONObject().put("id", it.id).put("title", it.title).put("content", it.content)) }
            val response = HubApi.saveAdminPolicyDraft(baseUrl, activeToken, json)
            if (!response.optBoolean("saved", false)) error("Server did not confirm that the policy draft was saved.")
            status = if (manual) "Draft saved and confirmed by server • ${snapshot.size} pages"
                else "Autosaved and confirmed by server • ${snapshot.size} pages"
        } catch (failure: Throwable) {
            status = "Policy draft save failed: ${failure.message ?: "check connection"}"
            if ((failure as? HubApiException)?.statusCode == 401) showReauth = true
        } finally {
            saving = false
            policySaveMutex.unlock()
        }
    }

    LaunchedEffect(pages, loaded, activeToken) {
        if (!loaded) return@LaunchedEffect
        kotlinx.coroutines.delay(1_000)
        persistDraft(manual = false)
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("PRIVACY POLICY EDITOR", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text("Editable policy text for the whole app and its services. Draft changes autosave to Worker/D1; users see the published version after you publish it. Review every statement before publishing.",
            fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val policyValidation = when {
            pages.isEmpty() -> "Add at least one policy page before saving or publishing."
            pages.size > 100 -> "Policy can contain no more than 100 pages."
            pages.any { it.id.isBlank() || it.title.isBlank() || it.content.isBlank() } -> "Every policy page needs a non-empty unique ID, title and content."
            pages.map { it.id }.distinct().size != pages.size -> "Policy page IDs must be unique."
            pages.any { it.content.length > 30_000 } -> "Each policy page must be 30,000 characters or fewer."
            pages.sumOf { it.content.length } > 250_000 -> "Policy text exceeds the 250,000-character total limit."
            else -> ""
        }
        val publishedDateLabel = remember(publishedAt) {
            if (publishedAt.isBlank()) "Not published yet" else runCatching {
                java.time.Instant.parse(publishedAt).atZone(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault()))
            }.getOrElse { publishedAt }
        }
        Text("Published version: ${if (!loaded && status.contains("failed", true)) "Unknown (load failed)" else if (publishedVersion > 0) publishedVersion else if (loaded) "Not published" else "Loading…"} • Date: $publishedDateLabel • ${if (saving) "Saving…" else status}",
            fontSize = 10.sp, color = if (status.contains("failed", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(enabled = loaded && !saving, onClick = {
                pages = pages + PolicyEditorPage("policy-page-${System.currentTimeMillis()}", "New policy page", "Write the policy content here.")
            }, modifier = Modifier.fillMaxWidth()) { Text("Add page") }
                        Button(enabled = loaded && !saving && policyValidation.isBlank(), onClick = {
                            scope.launch {
                                policySaveMutex.lock()
                                try {
                                    saving = true
                                    val json = JSONArray()
                                    val snapshot = pages.toList()
                                    snapshot.forEach { json.put(JSONObject().put("id", it.id).put("title", it.title).put("content", it.content)) }
                                    val saved = HubApi.saveAdminPolicyDraft(baseUrl, activeToken, json)
                                    if (!saved.optBoolean("saved", false)) error("Server did not confirm the draft save.")
                                    val response = HubApi.publishAdminPolicy(baseUrl, activeToken)
                                    if (!response.optBoolean("published", false)) error("Server did not confirm policy publication.")
                                    val published = response.optJSONObject("policy") ?: error("Published policy version missing from server response.")
                                    publishedVersion = published.optInt("version", 0)
                                    publishedAt = published.optString("publishedAt").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
                                    if (publishedVersion < 1) error("Server returned an invalid published version.")
                                    status = "Published version ${publishedVersion} confirmed by server"
                                } catch (failure: Throwable) {
                                    status = "Publish failed: ${failure.message ?: "unknown error"}"
                                    if ((failure as? HubApiException)?.statusCode == 401) showReauth = true
                                } finally {
                                    saving = false
                                    policySaveMutex.unlock()
                                }
                            }
                        }) { Text("Publish Version") }
            
                        OutlinedButton(enabled = loaded && !saving && publishedVersion > 0, onClick = { confirmDeletePolicy = true }) {
                            Text("Delete Published Policy")
                        }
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
        if (confirmDeletePolicy) {
            AlertDialog(
                onDismissRequest = { confirmDeletePolicy = false },
                title = { Text("Delete the published policy?") },
                text = { Text("This removes the published policy and draft, and purges related user consent/rejection records. Security audit records remain. Users will be blocked from policy-gated access until a new policy is published.") },
                confirmButton = {
                    TextButton(enabled = !saving, onClick = {
                        scope.launch {
                            saving = true
                            runCatching { HubApi.deleteAdminPolicy(baseUrl, activeToken) }
                                .onSuccess {
                                    pages = starter
                                    publishedVersion = 0
                                    publishedAt = ""
                                    loaded = false
                                    status = "Policy deleted; related user records purged."
                                }
                                .onFailure { failure -> status = "Policy delete failed: ${failure.message ?: "unknown error"}"; if ((failure as? HubApiException)?.statusCode == 401) showReauth = true }
                            saving = false
                            confirmDeletePolicy = false
                        }
                    }) { Text("Delete policy") }
                },
                dismissButton = { TextButton(onClick = { confirmDeletePolicy = false }) { Text("Cancel") } }
            )
        }
        if (!loaded && status.contains("failed", true)) {
            OutlinedButton(onClick = { scope.launch { runCatching { HubApi.adminPolicy(baseUrl, activeToken) }.onSuccess { response ->
                val draft = response.optJSONObject("draft") ?: JSONObject()
                val published = response.optJSONObject("published") ?: JSONObject()
                val rows = draft.optJSONArray("pages") ?: published.optJSONArray("pages")
                if (rows != null && rows.length() > 0) pages = (0 until rows.length()).mapNotNull { index -> rows.optJSONObject(index)?.let { PolicyEditorPage(it.optString("id"), it.optString("title"), it.optString("content")) } }.ifEmpty { starter }
                else pages = starter
                publishedVersion = published.optInt("version", 0); publishedAt = published.optString("publishedAt").takeIf { it.isNotBlank() && it != "null" }.orEmpty(); loaded = true; status = "Policy loaded from server"
            }.onFailure { failure -> status = "Policy load failed: ${failure.message ?: "unknown error"}"; if ((failure as? HubApiException)?.statusCode == 401) showReauth = true } } }, enabled = !saving) { Text("Retry policy load") }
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
        if (showReauth) {
            AlertDialog(onDismissRequest = { if (!reauthBusy) { showReauth = false; adminCode = "" } },
                title = { Text("Re-unlock Administrator") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Admin session expire ya invalid hai. Apna existing Admin Code enter karein. Code save nahi hoga.")
                    OutlinedTextField(value = adminCode, onValueChange = { adminCode = it.filter(Char::isLetterOrDigit).take(12) },
                        label = { Text("Admin Code") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                } },
                confirmButton = { TextButton(enabled = !reauthBusy && adminCode.isNotBlank(), onClick = {
                    scope.launch {
                        reauthBusy = true
                        try {
                            val freshToken = HubApi.adminUnlock(baseUrl, adminCode)
                            LocalAuthStore.startAdminSession(vault, freshToken, baseUrl)
                            activeToken = freshToken
                            onTokenRefreshed(freshToken)
                            showReauth = false; adminCode = ""; status = "Admin session renewed."
                        } catch (failure: Throwable) { status = "Admin re-unlock failed: ${failure.message ?: "verification failed"}" }
                        finally { adminCode = ""; reauthBusy = false }
                    }
                }) { Text(if (reauthBusy) "Verifying…" else "Re-unlock") } },
                dismissButton = { TextButton(enabled = !reauthBusy, onClick = { adminCode = ""; showReauth = false }) { Text("Cancel") } })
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
        val plain = runCatching { withContext(Dispatchers.Default) { MessageCrypto.decryptText(vault, "admin", envelope) } }
            .getOrElse { "[Unavailable: message is not wrapped for the registered Admin key.]" }
        val display = if (plain.startsWith("@@SHAHZAD_FILE@@")) {
            runCatching {
                val pointer = JSONObject(plain.removePrefix("@@SHAHZAD_FILE@@"))
                val encrypted = HubApi.downloadFile(baseUrl, token, pointer.getString("fileId"))
                val media = withContext(Dispatchers.Default) { MessageCrypto.decryptBytes(vault, "admin", JSONObject(String(encrypted, Charsets.UTF_8))) }
                "MEDIA • " + pointer.optString("fileName") + " • " + pointer.optString("mimeType") + " • " + media.size + " bytes (decrypted locally)"
            }.getOrElse { "[Media unavailable: encrypted attachment could not be decrypted with the Admin key.]" }
        } else plain
        val deletedLabel = row.optString("deletedAt").takeIf { it.isNotBlank() && it != "null" }?.let { " • Deleted: $it" }.orEmpty()
        val senderLabel = if (row.optString("senderVipId") == "admin") "Administrator" else "VIP ID: " + row.optString("senderVipId")
        val metadata = "Chat ID: " + row.optString("chatId") + " • Sender: " + senderLabel +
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
    var adminAccessToken by remember(baseUrl, token) { mutableStateOf(token) }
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
        "new_members" to "New Joiners",
        "users" to "User Directory",
        "history" to "User Chat History",
        "policy" to "Add Policy"
    )
    fun jumpToAdminSection(id: String) {
        activeAdminSection = id
        scope.launch {
            val target = sectionOffsets[id] ?: return@launch
            adminScrollState.animateScrollTo(target.coerceAtLeast(0))
        }
    }
    var config by remember { mutableStateOf(JSONObject()) }
    var configDraftDirty by remember { mutableStateOf(false) }
    var hasUndeployedChanges by remember { mutableStateOf(false) }
    var configNotice by remember { mutableStateOf("") }
    var users by remember { mutableStateOf(JSONArray()) }
    var analytics by remember { mutableStateOf(JSONObject()) }
    var selectedUser by remember { mutableStateOf("") }
    var selectedUserMessagesEnabled by remember { mutableStateOf(true) }
    var userMessageToggleBusy by remember { mutableStateOf(false) }
    var selectedUserSelfAwareness by remember { mutableStateOf<JSONObject?>(null) }
    var selfAwarenessAllowedFields by remember { mutableStateOf(setOf("likes","listensTo","dislikes","communicationPreferences","learningPreferences","interests","selfDescription")) }
    var selfAwarenessPolicyNotice by remember { mutableStateOf("Policy not loaded yet.") }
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
    var adminReplyDraft by remember { mutableStateOf("") }
    var adminReplySending by remember { mutableStateOf(false) }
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
    var screenshotProtectionEnabled by remember { mutableStateOf(false) }
    var serverHealth by remember { mutableStateOf(JSONObject()) }
    var serverHealthChecked by remember { mutableStateOf(false) }
    var driveStatus by remember { mutableStateOf(JSONObject()) }
    var aiProviderStatus by remember { mutableStateOf(JSONObject()) }
    var providerRegistry by remember { mutableStateOf(JSONArray()) }
    var providerDrafts by remember { mutableStateOf<Map<String, JSONObject>>(emptyMap()) }
    var providerRegistryNotice by remember { mutableStateOf("") }
    var newProviderId by remember { mutableStateOf("") }
    var newProviderName by remember { mutableStateOf("") }
    var newProviderModel by remember { mutableStateOf("") }
    var newProviderEndpoint by remember { mutableStateOf("") }
    var newProviderProtocol by remember { mutableStateOf("GEMINI") }
    var newProviderApiKey by remember { mutableStateOf("") }
    var newProviderPriority by remember { mutableStateOf("100") }
    var newProviderRequestCapacity by remember { mutableStateOf("1000") }
    var newProviderTokenCapacity by remember { mutableStateOf("1000000") }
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
                serverHealth = runCatching { HubApi.health(baseUrl) }
                    .getOrElse { JSONObject().put("error", it.message ?: "Server health check failed") }
                serverHealthChecked = true
                val loadedConfig = HubApi.adminConfig(baseUrl, adminAccessToken)
                config = loadedConfig
                hasUndeployedChanges = loadedConfig.optBoolean("hasUndeployedChanges", false)
                configDraftDirty = false
                runCatching { HubApi.adminSelfAwarenessPolicy(baseUrl, adminAccessToken) }
                    .onSuccess { response ->
                        val policy = response.optJSONObject("policy") ?: JSONObject()
                        val fields = policy.optJSONArray("allowedFields") ?: JSONArray()
                        selfAwarenessAllowedFields = (0 until fields.length()).map { fields.optString(it) }.toSet()
                        val activeEnabled = response.optBoolean("enabled", false)
                        val draftEnabled = response.optBoolean("draftEnabled", activeEnabled)
                        selfAwarenessPolicyNotice = when {
                            draftEnabled && !activeEnabled -> "Draft ON • Save and Deploy required"
                            !draftEnabled && activeEnabled -> "Draft OFF • Deploy required to disable"
                            activeEnabled -> "Master switch: ON • policy active"
                            else -> "Master switch: OFF • user summaries hidden"
                        }
                    }
                    .onFailure { selfAwarenessPolicyNotice = "Policy load failed: " + (it.message ?: "unknown error") }
                users = HubApi.adminUsers(baseUrl, adminAccessToken)
                analytics = HubApi.adminAnalytics(baseUrl, adminAccessToken)
                restrictions = HubApi.adminRestrictions(baseUrl, adminAccessToken)
                driveStatus = runCatching { HubApi.adminDriveStatus(baseUrl, adminAccessToken) }
                    .getOrElse { JSONObject().put("error", it.message ?: "Drive status unavailable") }
                aiProviderStatus = runCatching { HubApi.adminAiProviders(baseUrl, adminAccessToken) }
                    .getOrElse { JSONObject().put("error", it.message ?: "AI provider status unavailable") }
                providerRegistry = runCatching { HubApi.adminAiProviderRegistry(baseUrl, adminAccessToken) }.getOrElse {
                    providerRegistryNotice = "Provider registry load failed: " + (it.message ?: "unknown error")
                    JSONArray()
                }
                providerDrafts = (0 until providerRegistry.length()).mapNotNull { index ->
                    providerRegistry.optJSONObject(index)?.let { row -> row.optString("providerId") to JSONObject(row.toString()) }
                }.toMap()
                val providerRows = aiProviderStatus.optJSONObject("providers") ?: JSONObject()
                geminiModelInput = providerRows.optJSONObject("gemini")?.optString("model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
                groqModelInput = providerRows.optJSONObject("groq")?.optString("model", "openai/gpt-oss-120b") ?: "openai/gpt-oss-120b"
                cloudflareModelInput = providerRows.optJSONObject("cloudflare")?.optString("model", "@cf/meta/llama-3.3-70b-instruct-fp8-fast") ?: "@cf/meta/llama-3.3-70b-instruct-fp8-fast"
                val sharedUi = HubApi.adminUiConfig(baseUrl, adminAccessToken)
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
                screenshotProtectionEnabled = sharedUi.optBoolean("screenshotProtectionEnabled", false)
                vault.put("global_screen_capture_lock", screenshotProtectionEnabled.toString())
                var hostContext = context
                while (hostContext is ContextWrapper && hostContext !is Activity) hostContext = hostContext.baseContext
                (hostContext as? Activity)?.window?.let { window ->
                    if (screenshotProtectionEnabled) {
                        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
                error = ""
            } catch (e: Exception) {
                error = e.message ?: "Admin settings load nahi huin."
            } finally { loading = false }
        }
    }
    LaunchedEffect(baseUrl, adminAccessToken) {
        if (baseUrl.isNotBlank() && adminAccessToken.isNotBlank()) {
            while (true) {
                kotlinx.coroutines.delay(60_000L)
                runCatching { HubApi.adminUsers(baseUrl, adminAccessToken) }
                    .onSuccess { users = it }
                    .onFailure { error = "Admin-only New Joiners feed refresh failed: " + (it.message ?: "connection error") }
            }
        }
    }
    LaunchedEffect(adminChatSearch, baseUrl, adminAccessToken) {
        if (baseUrl.isNotBlank() && adminAccessToken.isNotBlank()) {
            kotlinx.coroutines.delay(250)
            runCatching { HubApi.adminChats(baseUrl, adminAccessToken, adminChatSearch) }
                .onSuccess { adminChatList = it }
                .onFailure { error = it.message ?: "VIP chat search load nahi hui." }
        }
    }

    LaunchedEffect(baseUrl, adminAccessToken, vault) {
        refresh()
        if (baseUrl.isNotBlank() && adminAccessToken.isNotBlank()) {
            runCatching {
                val publicKey = withContext(Dispatchers.Default) { MessageCrypto.ensureAdminKeyPair(vault) }
                HubApi.adminRegisterChatPublicKey(baseUrl, adminAccessToken, publicKey)
                adminChatLoading = true
                val rows = HubApi.adminChatMessages(baseUrl, adminAccessToken)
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
                    val plain = runCatching { withContext(Dispatchers.Default) { MessageCrypto.decryptText(vault, "admin", envelope) } }
                        .getOrElse { "[Unavailable: message predates Admin key registration or is not wrapped for Admin.]" }
                    val display = if (plain.startsWith("@@SHAHZAD_FILE@@")) {
                        runCatching {
                            val pointer = JSONObject(plain.removePrefix("@@SHAHZAD_FILE@@"))
                            val encrypted = HubApi.downloadFile(baseUrl, adminAccessToken, pointer.getString("fileId"))
                            val media = withContext(Dispatchers.Default) { MessageCrypto.decryptBytes(vault, "admin", JSONObject(String(encrypted, Charsets.UTF_8))) }
                            "MEDIA • " + pointer.optString("fileName") + " • " + pointer.optString("mimeType") + " • " + media.size + " bytes (decrypted locally)"
                        }.getOrElse { "[Media unavailable: attachment predates Admin key registration or Admin key envelope is missing.]" }
                    } else plain
                    val senderLabel = if (row.optString("senderVipId") == "admin") "Administrator" else "VIP ID: " + row.optString("senderVipId")
                    decoded += ("Chat ID: " + row.optString("chatId") + " • Sender: " + senderLabel + " • Receiver VIP ID: " + receiverText + " • " + time to display)
                }
                adminChatMessages = decoded
                error = ""
            }.onFailure { error = it.message ?: "Admin chat messages decrypt nahi ho sake." }
                .also { adminChatLoading = false }
        }
    }

    LaunchedEffect(baseUrl, adminAccessToken, vault) {
        if (baseUrl.isBlank() || adminAccessToken.isBlank()) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(20_000)
            runCatching { fetchAdminReviewMessages(baseUrl, adminAccessToken, vault) }
                .onSuccess { adminChatMessages = it }
                .onFailure { error = it.message ?: "Admin message refresh failed." }
        }
    }

    fun save(changes: JSONObject) {
        val updated = JSONObject(config.toString())
        // Master is intentionally locked ON. Study requests use local Algorithm mode;
        // keeping the registry enabled does not mean every message consumes AI credits.
        updated.put("toolsMasterEnabled", true)
        val enabledFeatures = JSONObject(updated.optJSONObject("features")?.toString() ?: "{}")
            .put("chat_ai_tools", true)
        updated.put("features", enabledFeatures)
        val enabledTools = JSONObject(updated.optJSONObject("tools")?.toString() ?: "{}")
        for (number in 1..104) enabledTools.put(number.toString(), true)
        updated.put("tools", enabledTools)
        changes.optJSONObject("features")?.let { patch ->
            val merged = JSONObject(updated.optJSONObject("features")?.toString() ?: "{}")
            val keys = patch.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (patch.opt(key) is Boolean) merged.put(key, patch.optBoolean(key))
            }
            updated.put("features", merged)
        }
        changes.optJSONObject("tools")?.let { patch ->
            val merged = JSONObject(updated.optJSONObject("tools")?.toString() ?: "{}")
            val keys = patch.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (patch.opt(key) is Boolean) merged.put(key, patch.optBoolean(key))
            }
            updated.put("tools", merged)
        }
        config = updated
        configDraftDirty = true
        configNotice = "Unsaved changes • press Save before Deploy."
        error = ""
    }

    val features = config.optJSONObject("features") ?: JSONObject()
    val tools = config.optJSONObject("tools") ?: JSONObject()
    fun saveConfigDraft() {
        scope.launch {
            saving = true
            try {
                val payloadFeatures = JSONObject(features.toString()).put("chat_ai_tools", true)
                val payloadTools = JSONObject(tools.toString())
                for (number in 1..104) payloadTools.put(number.toString(), true)
                val payload = JSONObject()
                    .put("toolsMasterEnabled", true)
                    .put("features", payloadFeatures)
                    .put("tools", payloadTools)
                HubApi.updateAdminConfig(baseUrl, adminAccessToken, payload)
                val updated = HubApi.adminConfig(baseUrl, adminAccessToken)
                config = updated
                hasUndeployedChanges = updated.optBoolean("hasUndeployedChanges", false)
                configDraftDirty = false
                configNotice = if (hasUndeployedChanges) "Saved to Admin draft • Deploy to Users is still required."
                    else "Saved • no pending deployment."
                error = ""
            } catch (e: Exception) {
                error = e.message ?: "Admin draft save failed."
            } finally { saving = false }
        }
    }
    fun deployConfig() {
        if (configDraftDirty) {
            configNotice = "Pehle Save dabayein, phir Deploy karein."
            return
        }
        scope.launch {
            saving = true
            try {
                HubApi.deployAdminConfig(baseUrl, adminAccessToken)
                val updated = HubApi.adminConfig(baseUrl, adminAccessToken)
                config = updated
                hasUndeployedChanges = updated.optBoolean("hasUndeployedChanges", false)
                configDraftDirty = false
                configNotice = if (hasUndeployedChanges) "Deployment incomplete • changes remain pending."
                    else "Deployed successfully • settings are active for all users."
                error = ""
            } catch (e: Exception) {
                error = e.message ?: "Deploy to Users failed."
            } finally { saving = false }
        }
    }
    fun saveUiConfig() {
        scope.launch {
            saving = true
            try {
                val result = HubApi.updateAdminUiConfig(baseUrl, adminAccessToken,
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
                if (!result.optBoolean("saved")) error("Server did not confirm the UI settings save.")
                vault.put("global_screen_capture_lock", screenshotProtectionEnabled.toString())
                var hostContext = context
                while (hostContext is ContextWrapper && hostContext !is Activity) hostContext = hostContext.baseContext
                (hostContext as? Activity)?.window?.let { window ->
                    if (screenshotProtectionEnabled) {
                        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
                notice = "Live UI settings D1 mein sync ho gayin."
                error = ""
            } catch (e: Exception) { error = e.message ?: "UI settings save nahi huin." }
            finally { saving = false }
        }
    }

    fun moderate(action: String) {
        scope.launch {
            saving = true
            try {
                HubApi.adminModeration(baseUrl, adminAccessToken, action, moderationVipId, moderationReason, 24)
                restrictions = HubApi.adminRestrictions(baseUrl, adminAccessToken)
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
        "videos_send" to "Videos Send",
        "audio_voice_send" to "Audio / Voice Send",
        "files_attachments" to "Files / Attachments",
        "statuses" to "Statuses",
        "app_issue" to "App Issue Reports",
        "wallpapers" to "VIP Wallpapers",
        "app_builder" to "App Builder (Intent Gate)",
        "web_research" to "Web Research Engine (Master)",
        "ziauddin_academic_research" to "Ziauddin Board Academic Research (Master)",
        "self_awareness" to "User Self-Awareness (Master)"
    )

    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().onGloballyPositioned { scrollContainerTop = it.positionInRoot().y.toInt() }
            .heightIn(max = 680.dp).verticalScroll(adminScrollState).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                adminSections.forEachIndexed { index, section ->
                    val sectionColors = listOf(0xFF176B87,0xFF8A4F00,0xFF176B45,0xFF5B4B9A,0xFF9A3F66,
                        0xFF176A78,0xFF9B3D32,0xFF476A36,0xFF7652A3,0xFF8A5A24,0xFF3C647D,0xFF72503A,0xFF375F67,0xFF176B87,0xFF26745C)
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
            AdminPolicyEditor(vault, baseUrl, adminAccessToken, onTokenRefreshed = { adminAccessToken = it; refresh() }, modifier = Modifier.onGloballyPositioned { sectionOffsets["policy"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value })
            HorizontalDivider()
            Text("ADMIN CONTROL CENTER", Modifier.onGloballyPositioned {
                sectionOffsets["overview"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value
            }, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("104 tools aur user features ke changes pehle draft mein Save hote hain; Deploy to Users ke baad hi active hote hain.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("SERVER STATUS", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        TextButton(enabled = !saving, onClick = {
                            scope.launch {
                                serverHealth = runCatching { HubApi.health(baseUrl) }
                                    .getOrElse { JSONObject().put("error", it.message ?: "Server health check failed") }
                                serverHealthChecked = true
                            }
                        }) { Text("Refresh") }
                    }
                    val serverActive = serverHealth.optBoolean("ok", false)
                    val serverError = serverHealth.optString("error")
                    val serverLabel = when {
                        !serverHealthChecked -> "Not Tested"
                        serverActive -> "Active"
                        serverError.isNotBlank() -> "Error"
                        else -> "Inactive"
                    }
                    Text(
                        serverLabel + if (serverActive) " • Worker + D1 health check passed" else "",
                        color = if (serverActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                    if (!serverActive) {
                        Text(
                            if (!serverHealthChecked) "Server health abhi check nahi hui."
                            else serverError.ifBlank { "Worker ya D1 ne successful health response confirm nahi ki." },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp
                        )
                    } else {
                        Text("Checked: " + serverHealth.optString("time", "time unavailable"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                    }
                }
            }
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
                                        val authorizationUrl = HubApi.adminDriveConnect(baseUrl, adminAccessToken)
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
                                    driveStatus = runCatching { HubApi.adminDriveStatus(baseUrl, adminAccessToken) }
                                        .getOrElse { JSONObject().put("error", it.message ?: "Drive status unavailable") }
                                }
                            }
                        ) { Text("Refresh status") }
                    }
                }
            }
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("DYNAMIC MULTI-PROVIDER AI REGISTRY", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("Har provider apni horizontal row mein. API key read-back kabhi nahi hoti; sirf Set / Not Set status dikhaya jata hai. Keys server-side encrypted rehti hain.",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Configured providers: " + providerRegistry.length(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        TextButton(enabled = !saving, onClick = {
                            scope.launch {
                                runCatching { HubApi.adminAiProviderRegistry(baseUrl, adminAccessToken) }
                                    .onSuccess { rows ->
                                        providerRegistry = rows
                                        providerDrafts = (0 until rows.length()).mapNotNull { n ->
                                            rows.optJSONObject(n)?.let { it.optString("providerId") to JSONObject(it.toString()) }
                                        }.toMap()
                                        providerRegistryNotice = "Registry refreshed."
                                    }.onFailure { providerRegistryNotice = "Refresh failed: " + (it.message ?: "unknown error") }
                            }
                        }) { Text("Refresh") }
                    }
                    if (providerRegistry.length() == 0) {
                        Text(
                            "No AI provider is configured on this backend yet. Add a Gemini provider, enter its API key, Save, Test, then enable it. Without a provider, managed AI chat cannot generate model answers.",
                            fontSize = 10.sp, color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (providerRegistryNotice.isNotBlank()) Text(providerRegistryNotice, fontSize = 10.sp,
                        color = if (providerRegistryNotice.contains("failed", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
                    for (index in 0 until providerRegistry.length()) {
                        val row = providerRegistry.optJSONObject(index) ?: continue
                        val id = row.optString("providerId")
                        val draft = providerDrafts[id] ?: JSONObject(row.toString())
                        fun field(name: String, value: String) {
                            providerDrafts = providerDrafts.toMutableMap().also { map ->
                                map[id] = JSONObject(draft.toString()).put(name, value)
                            }
                        }
                        val draftEnabled = draft.optBoolean("enabled", draft.optInt("enabled", 0) == 1) || draft.optInt("enabled", 0) == 1
                        val keyIsSet = draft.optBoolean("keyConfigured", false) || draft.optInt("keyConfigured", 0) == 1
                        var keyInput by remember(id) { mutableStateOf("") }
                        Card(shape = RoundedCornerShape(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Column(Modifier.width(145.dp)) {
                                    Text(draft.optString("displayName", id), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text(id, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(if (keyIsSet) "API key: Set" else "API key: Not Set",
                                        color = if (keyIsSet) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                }
                                OutlinedTextField(draft.optString("displayName"), { field("displayName", it.take(80)) }, Modifier.width(155.dp), label = { Text("Provider name") }, singleLine = true)
                                OutlinedTextField(draft.optString("modelName"), { field("modelName", it.take(160)) }, Modifier.width(185.dp), label = { Text("Model") }, singleLine = true)
                                OutlinedTextField(draft.optString("endpointUrl"), { field("endpointUrl", it.take(500)) }, Modifier.width(245.dp), label = { Text("Endpoint URL") }, singleLine = true)
                                OutlinedTextField(draft.optString("protocol"), { field("protocol", it.uppercase().take(32)) }, Modifier.width(155.dp), label = { Text("Protocol") }, singleLine = true)
                                OutlinedTextField(draft.optInt("priority", 100).toString(), { field("priority", it.filter(Char::isDigit).take(6)) }, Modifier.width(100.dp), label = { Text("Priority") }, singleLine = true)
                                OutlinedTextField(draft.optInt("dailyRequestCapacity", 1000).toString(), { field("dailyRequestCapacity", it.filter(Char::isDigit).take(7)) }, Modifier.width(125.dp), label = { Text("Daily requests") }, singleLine = true)
                                OutlinedTextField(draft.optLong("dailyTokenCapacity", 1000000L).toString(), { field("dailyTokenCapacity", it.filter(Char::isDigit).take(10)) }, Modifier.width(135.dp), label = { Text("Daily tokens") }, singleLine = true)
                                OutlinedTextField(keyInput, { keyInput = it.take(512) }, Modifier.width(190.dp),
                                    label = { Text("New API key (blank keeps key)") }, singleLine = true,
                                    visualTransformation = PasswordVisualTransformation())
                                Column(Modifier.width(100.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Enabled", fontSize = 10.sp)
                                    Switch(checked = draftEnabled, onCheckedChange = { field("enabled", it.toString()) }, enabled = !saving)
                                }
                                Text(
                                    "Health: " + draft.optString("healthStatus", "UNKNOWN") + " • Failures: " + draft.optInt("consecutiveFailures") +
                                        " • Latency: " + draft.optString("lastLatencyMs", "—") + " ms",
                                    Modifier.width(220.dp), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(enabled = !saving, onClick = {
                                    scope.launch {
                                        saving = true
                                        runCatching {
                                            val body = JSONObject().put("providerId", id)
                                                .put("displayName", draft.optString("displayName"))
                                                .put("modelName", draft.optString("modelName"))
                                                .put("endpointUrl", draft.optString("endpointUrl"))
                                                .put("protocol", draft.optString("protocol"))
                                                .put("priority", draft.optInt("priority", 100))
                                                .put("dailyRequestCapacity", draft.optInt("dailyRequestCapacity", 1000))
                                                .put("dailyTokenCapacity", draft.optLong("dailyTokenCapacity", 1000000L))
                                                .put("enabled", draftEnabled)
                                            if (keyInput.isNotBlank()) body.put("apiKey", keyInput.trim())
                                            HubApi.saveAdminAiProvider(baseUrl, adminAccessToken, body)
                                            providerRegistry = HubApi.adminAiProviderRegistry(baseUrl, adminAccessToken)
                                            providerDrafts = (0 until providerRegistry.length()).mapNotNull { n ->
                                                providerRegistry.optJSONObject(n)?.let { it.optString("providerId") to JSONObject(it.toString()) }
                                            }.toMap()
                                            keyInput = ""
                                            providerRegistryNotice = id + " saved. Secret read-back is disabled."
                                        }.onFailure { providerRegistryNotice = "Save failed: " + (it.message ?: "unknown error") }
                                        saving = false
                                    }
                                }) { Text("Save") }
                                OutlinedButton(enabled = !saving, onClick = {
                                    scope.launch {
                                        saving = true
                                        runCatching { HubApi.testAdminAiProvider(baseUrl, adminAccessToken, id) }
                                            .onSuccess { result ->
                                                providerRegistryNotice = id + " test: " + result.optString("status") + " • " + result.optString("latencyMs") + " ms"
                                                providerRegistry = HubApi.adminAiProviderRegistry(baseUrl, adminAccessToken)
                                                providerDrafts = (0 until providerRegistry.length()).mapNotNull { n ->
                                                    providerRegistry.optJSONObject(n)?.let { it.optString("providerId") to JSONObject(it.toString()) }
                                                }.toMap()
                                            }.onFailure { providerRegistryNotice = id + " test failed: " + (it.message ?: "unknown error") }
                                        saving = false
                                    }
                                }) { Text("Test") }
                                TextButton(enabled = !saving, onClick = {
                                    scope.launch {
                                        saving = true
                                        runCatching { HubApi.deleteAdminAiProvider(baseUrl, adminAccessToken, id) }
                                            .onSuccess {
                                                providerRegistry = HubApi.adminAiProviderRegistry(baseUrl, adminAccessToken)
                                                providerDrafts = (0 until providerRegistry.length()).mapNotNull { n ->
                                                    providerRegistry.optJSONObject(n)?.let { it.optString("providerId") to JSONObject(it.toString()) }
                                                }.toMap()
                                                providerRegistryNotice = id + " deleted."
                                            }.onFailure { providerRegistryNotice = "Delete failed: " + (it.message ?: "unknown error") }
                                        saving = false
                                    }
                                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                    HorizontalDivider()
                    Text("ADD PROVIDER", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        OutlinedTextField(newProviderId, { newProviderId = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '-' || c == '_' }.take(64) }, Modifier.width(150.dp), label = { Text("Provider ID") }, singleLine = true)
                        OutlinedTextField(newProviderName, { newProviderName = it.take(80) }, Modifier.width(165.dp), label = { Text("Name") }, singleLine = true)
                        OutlinedTextField(newProviderModel, { newProviderModel = it.take(160) }, Modifier.width(190.dp), label = { Text("Model") }, singleLine = true)
                        OutlinedTextField(newProviderEndpoint, { newProviderEndpoint = it.take(500) }, Modifier.width(260.dp), label = { Text("HTTPS endpoint") }, singleLine = true)
                        OutlinedTextField(newProviderProtocol, { newProviderProtocol = it.uppercase().take(32) }, Modifier.width(190.dp), label = { Text("Protocol: GEMINI / GROQ / OPENAI_COMPATIBLE") }, singleLine = true)
                    }
                    OutlinedTextField(newProviderApiKey, { newProviderApiKey = it.take(512) }, Modifier.fillMaxWidth(),
                        label = { Text("API key (masked while entering)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        OutlinedTextField(newProviderPriority, { newProviderPriority = it.filter(Char::isDigit).take(6) }, Modifier.width(110.dp), label = { Text("Priority") }, singleLine = true)
                        OutlinedTextField(newProviderRequestCapacity, { newProviderRequestCapacity = it.filter(Char::isDigit).take(7) }, Modifier.width(135.dp), label = { Text("Daily requests") }, singleLine = true)
                        OutlinedTextField(newProviderTokenCapacity, { newProviderTokenCapacity = it.filter(Char::isDigit).take(10) }, Modifier.width(140.dp), label = { Text("Daily tokens") }, singleLine = true)
                    }
                    Button(enabled = !saving && newProviderId.length >= 2 && newProviderName.isNotBlank() &&
                        newProviderModel.isNotBlank() && newProviderEndpoint.isNotBlank() && newProviderApiKey.length >= 12,
                        onClick = {
                            scope.launch {
                                saving = true
                                runCatching {
                                    HubApi.saveAdminAiProvider(baseUrl, adminAccessToken, JSONObject()
                                        .put("providerId", newProviderId).put("displayName", newProviderName)
                                        .put("modelName", newProviderModel).put("endpointUrl", newProviderEndpoint)
                                        .put("protocol", newProviderProtocol).put("apiKey", newProviderApiKey)
                                        .put("priority", newProviderPriority.toIntOrNull() ?: 100)
                                        .put("dailyRequestCapacity", newProviderRequestCapacity.toIntOrNull() ?: 1000)
                                        .put("dailyTokenCapacity", newProviderTokenCapacity.toLongOrNull() ?: 1000000L)
                                        .put("enabled", false))
                                    providerRegistry = HubApi.adminAiProviderRegistry(baseUrl, adminAccessToken)
                                    providerDrafts = (0 until providerRegistry.length()).mapNotNull { n ->
                                        providerRegistry.optJSONObject(n)?.let { it.optString("providerId") to JSONObject(it.toString()) }
                                    }.toMap()
                                    newProviderId = ""; newProviderName = ""; newProviderModel = ""; newProviderEndpoint = ""; newProviderApiKey = ""
                                    providerRegistryNotice = "Provider added. Key is encrypted and never read back."
                                }.onFailure { providerRegistryNotice = "Add failed: " + (it.message ?: "unknown error") }
                                saving = false
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Add Provider") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("All Agent AI Tools", Modifier.onGloballyPositioned { sectionOffsets["agent"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.SemiBold)
                    Text("Master switch: ON • locked (all 104 tools enabled)",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = true,
                    enabled = false,
                    onCheckedChange = { }
                )
            }
            HorizontalDivider()
            Text("User Features", Modifier.onGloballyPositioned { sectionOffsets["features"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold)
            featureRows.forEach { (key, label) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), fontSize = 13.sp)
                    Switch(
                        checked = features.optBoolean(key, key !in setOf("app_builder", "ziauddin_academic_research", "self_awareness")),
                        enabled = !saving && !loading,
                        onCheckedChange = { save(JSONObject().put("features", JSONObject().put(key, it))) }
                    )
                }
            }
            HorizontalDivider()
            Text(
                when {
                    configDraftDirty -> "Status: Unsaved changes"
                    hasUndeployedChanges -> "Status: Saved draft • not deployed to users"
                    else -> "Status: Deployed • active for all users"
                },
                fontSize = 10.sp,
                color = if (configDraftDirty || hasUndeployedChanges) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
            )
            if (configNotice.isNotBlank()) Text(configNotice, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !saving && !loading && configDraftDirty,
                    onClick = { saveConfigDraft() },
                    modifier = Modifier.weight(1f)
                ) { Text(if (saving) "Saving…" else "Save") }
                Button(
                    enabled = !saving && !loading && !configDraftDirty && hasUndeployedChanges,
                    onClick = { deployConfig() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (configDraftDirty || hasUndeployedChanges) androidx.compose.ui.graphics.Color(0xFFD32F2F) else androidx.compose.ui.graphics.Color.White,
                        contentColor = if (configDraftDirty || hasUndeployedChanges) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Black
                    )
                ) { Text(if (hasUndeployedChanges || configDraftDirty) "Deploy to Users" else "Deployed ✓") }
            }
            HorizontalDivider()
            Text("SELF-AWARENESS POLICY ENGINE", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("Sirf user ke khud likhe huay preferences. Private chats, listening history ya behavior ko scan/infer nahi kiya jata. Consent user ke control mein rahega; Admin policy consent ko bypass nahi kar sakti.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(selfAwarenessPolicyNotice, fontSize = 10.sp, color = MaterialTheme.colorScheme.secondary)
            val selfAwarenessOptions = listOf(
                "likes" to "Things user likes",
                "listensTo" to "Music / audio preferences",
                "dislikes" to "Things user avoids",
                "communicationPreferences" to "Communication preferences",
                "learningPreferences" to "Learning preferences",
                "interests" to "Interests",
                "selfDescription" to "User-written self-description"
            )
            selfAwarenessOptions.forEach { (key, label) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), fontSize = 11.sp)
                    Checkbox(checked = key in selfAwarenessAllowedFields, onCheckedChange = { checked ->
                        selfAwarenessAllowedFields = if (checked) selfAwarenessAllowedFields + key else selfAwarenessAllowedFields - key
                    })
                }
            }
            Button(
                onClick = {
                    scope.launch {
                        saving = true
                        runCatching {
                            HubApi.updateAdminSelfAwarenessPolicy(
                                baseUrl, adminAccessToken, features.optBoolean("self_awareness", false),
                                JSONArray(selfAwarenessOptions.map { it.first }.filter { it in selfAwarenessAllowedFields })
                            )
                        }.onSuccess { result ->
                            val updated = HubApi.adminConfig(baseUrl, adminAccessToken)
                            config = updated
                            hasUndeployedChanges = updated.optBoolean("hasUndeployedChanges", false)
                            configDraftDirty = false
                            selfAwarenessPolicyNotice = if (result.optBoolean("requiresDeploy")) "Policy draft saved • Deploy to Users to activate master switch changes." else "Policy saved."
                            configNotice = if (hasUndeployedChanges) "Saved draft • Deploy to Users is still required." else "Policy saved • no pending deployment."
                            error = ""
                        }.onFailure { error = it.message ?: "Self-awareness policy save nahi hui." }
                        saving = false
                    }
                },
                enabled = !saving && selfAwarenessAllowedFields.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Self-Awareness Policy") }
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
                value = adminChatSearch, onValueChange = {
                    adminChatSearch = it.take(80)
                    selectedAdminChatId = ""
                    selectedUser = ""
                    activity = null
                    selectedUserSelfAwareness = null
                    selectedUserMessages = emptyList()
                    selectedUserLoading = false
                    selectedUserLoadError = ""
                    adminReplyDraft = ""
                },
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
                            val publicKey = withContext(Dispatchers.Default) { MessageCrypto.ensureAdminKeyPair(vault) }
                            HubApi.adminRegisterChatPublicKey(baseUrl, adminAccessToken, publicKey)
                            val rows = HubApi.adminChatMessages(baseUrl, adminAccessToken)
                            val decoded = mutableListOf<Pair<String, String>>()
                            for (i in 0 until rows.length()) {
                                val row = rows.optJSONObject(i) ?: continue
                                val envelope = row.optJSONObject("envelope") ?: continue
                                val receiverIds = row.optJSONArray("receiverVipIds") ?: JSONArray()
                                val receiverText = (0 until receiverIds.length()).map { receiverIds.optString(it) }.joinToString(", ")
                                val time = runCatching { java.time.Instant.parse(row.optString("createdAt")).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a", java.util.Locale.getDefault())) }.getOrDefault(row.optString("createdAt"))
                                val plain = runCatching { withContext(Dispatchers.Default) { MessageCrypto.decryptText(vault, "admin", envelope) } }
                                    .getOrElse { "[Unavailable: message predates Admin key registration or is not wrapped for Admin.]" }
                                val display = if (plain.startsWith("@@SHAHZAD_FILE@@")) {
                                    runCatching {
                                        val pointer = JSONObject(plain.removePrefix("@@SHAHZAD_FILE@@"))
                                        val encrypted = HubApi.downloadFile(baseUrl, adminAccessToken, pointer.getString("fileId"))
                                        val media = withContext(Dispatchers.Default) { MessageCrypto.decryptBytes(vault, "admin", JSONObject(String(encrypted, Charsets.UTF_8))) }
                                        "MEDIA • " + pointer.optString("fileName") + " • " + pointer.optString("mimeType") + " • " + media.size + " bytes (decrypted locally)"
                                    }.getOrElse { "[Media unavailable: attachment predates Admin key registration or Admin key envelope is missing.]" }
                                } else plain
                                val senderLabel = if (row.optString("senderVipId") == "admin") "Administrator" else "VIP ID: " + row.optString("senderVipId")
                                decoded += ("Sender: " + senderLabel + " • Receiver VIP ID: " + receiverText + " • " + time to display)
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
            if (selectedAdminChatId.isNotBlank()) {
                val selectedChatRow = (0 until adminChatList.length())
                    .mapNotNull { adminChatList.optJSONObject(it) }
                    .firstOrNull { it.optString("chatId") == selectedAdminChatId }
                if (selectedChatRow != null) {
                    Text("REPLY AS ADMINISTRATOR", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("Replies are visibly labelled Administrator, encrypted for every participant and the Admin device, and access-audited.",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = adminReplyDraft,
                        onValueChange = { adminReplyDraft = it.take(4000) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Write a reply to this VIP chat") },
                        minLines = 2,
                        maxLines = 5
                    )
                    Button(
                        enabled = adminReplyDraft.isNotBlank() && !adminReplySending && !adminChatLoading,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val outgoing = adminReplyDraft.trim()
                            val chatId = selectedAdminChatId
                            val members = selectedChatRow.optJSONArray("members") ?: JSONArray()
                            val memberIds = (0 until members.length())
                                .mapNotNull { members.optJSONObject(it)?.optString("userId") }
                                .filter { it.matches(Regex("\\d{7}")) }
                                .distinct()
                            scope.launch {
                                adminReplySending = true
                                try {
                                    require(memberIds.isNotEmpty()) { "Is chat mein valid VIP recipients nahi mile." }
                                    val adminPublicKey = withContext(Dispatchers.Default) {
                                        MessageCrypto.ensureAdminKeyPair(vault)
                                    }
                                    HubApi.adminRegisterChatPublicKey(baseUrl, adminAccessToken, adminPublicKey)
                                    val recipientKeys = HubApi.publicKeys(baseUrl, adminAccessToken, memberIds)
                                    val missing = memberIds.filter { recipientKeys[it].isNullOrBlank() }
                                    require(missing.isEmpty()) { "In VIP users ki encryption key missing hai: ${missing.joinToString()}" }
                                    val allKeys = recipientKeys + ("admin" to adminPublicKey)
                                    val envelope = withContext(Dispatchers.Default) {
                                        MessageCrypto.encryptText(outgoing, allKeys)
                                    }
                                    HubApi.adminSendChatMessage(baseUrl, adminAccessToken, chatId, envelope)
                                    adminReplyDraft = ""
                                    adminChatMessages = fetchAdminReviewMessages(baseUrl, adminAccessToken, vault)
                                    error = ""
                                    notice = "Reply sent as Administrator."
                                } catch (e: Exception) {
                                    error = e.message ?: "Admin reply send nahi ho saka."
                                } finally {
                                    adminReplySending = false
                                }
                            }
                        }
                    ) { Text(if (adminReplySending) "Sending…" else "Send as Administrator") }
                }
            }
            HorizontalDivider()
            HorizontalDivider()
            Text("ADMIN LIVE UI & THEME CONTROL", Modifier.onGloballyPositioned { sectionOffsets["ui"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Shared controls Worker/D1 mein save hotay hain. Clients config refresh par apply karte hain.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Screenshot protection (block capture)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Text(
                        (if (screenshotProtectionEnabled) "ON • Android FLAG_SECURE enabled app-wide" else "OFF • screenshots and screen recording may be allowed") +
                            "\nThis blocks capture; it does not take screenshots or save screenshot history.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                            val export = HubApi.adminExport(baseUrl, adminAccessToken)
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
                            val result = HubApi.adminExportToDrive(baseUrl, adminAccessToken)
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
            Text("PRIVATE ADMIN-ONLY NEW JOINERS FEED", Modifier.onGloballyPositioned { sectionOffsets["new_members"] = it.positionInRoot().y.toInt() - scrollContainerTop + adminScrollState.value }, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("Har successful signup automatically appears here. This is not a public/user channel; data is loaded only through the Admin-authorized users endpoint. Refresh interval: 60 seconds.", fontSize = 10.sp, color = MaterialTheme.colorScheme.secondary)
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("NEW JOINERS • " + users.length() + " registered accounts", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    for (i in 0 until minOf(users.length(), 20)) {
                        val row = users.optJSONObject(i) ?: continue
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.optString("displayName", "User"), fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                Text("VIP ID " + row.optString("userId") + " • " + row.optString("gender", "Not set"), fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(row.optString("createdAt", "Date unavailable").take(16).replace("T", " "), fontSize = 9.sp)
                        }
                        if (i < minOf(users.length(), 20) - 1) HorizontalDivider()
                    }
                    if (users.length() == 0) Text("Abhi koi registered user nahi.", fontSize = 10.sp)
                }
            }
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
                            selectedUserMessagesEnabled = row.optBoolean("messagesEnabled", true)
                            activity = null
                            selectedUserSelfAwareness = null
                            selectedUserMessages = emptyList()
                            selectedUserLoading = true
                            selectedUserLoadError = ""
                            scope.launch {
                                // Load account activity and message envelopes independently. A failure
                                // in the metadata endpoint must never prevent chat history from loading.
                                val activityResult = runCatching { HubApi.adminUserActivity(baseUrl, adminAccessToken, id) }
                                val messagesResult = runCatching { fetchAdminReviewMessages(baseUrl, adminAccessToken, vault, id) }
                                val selfAwarenessResult = runCatching { HubApi.adminUserSelfAwareness(baseUrl, adminAccessToken, id) }
                                activity = activityResult.getOrNull() ?: JSONObject()
                                selectedUserSelfAwareness = selfAwarenessResult.getOrNull()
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("User messaging: " + if (selectedUserMessagesEnabled) "ON" else "OFF",
                            fontWeight = FontWeight.SemiBold, fontSize = 11.sp,
                            color = if (selectedUserMessagesEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        Text("OFF karne par user ka agla message server par reject hoga.", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(enabled = !userMessageToggleBusy, onClick = {
                        scope.launch {
                            userMessageToggleBusy = true
                            runCatching {
                                HubApi.setAdminUserMessagesEnabled(baseUrl, adminAccessToken, selectedUser, !selectedUserMessagesEnabled)
                            }.onSuccess { result ->
                                selectedUserMessagesEnabled = result.optBoolean("messagesEnabled", !selectedUserMessagesEnabled)
                                for (index in 0 until users.length()) {
                                    val userRow = users.optJSONObject(index) ?: continue
                                    if (userRow.optString("userId") == selectedUser) userRow.put("messagesEnabled", selectedUserMessagesEnabled)
                                }
                                notice = if (selectedUserMessagesEnabled) "User messaging ON ho gayi." else "User messaging OFF ho gayi."
                            }.onFailure { failure ->
                                error = failure.message ?: "User messaging setting update nahi ho saki."
                            }
                            userMessageToggleBusy = false
                        }
                    }) { Text(if (selectedUserMessagesEnabled) "Turn OFF" else "Turn ON") }
                }
                selectedUserSelfAwareness?.let { insight ->
                    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("USER SELF-AWARENESS • CONSENT-BASED SUMMARY", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            val account = insight.optJSONObject("account") ?: JSONObject()
                            Text("${account.optString("displayName", "User")} • VIP ID ${account.optString("userId", selectedUser)} • Role ${account.optString("role", "USER")}",
                                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Gender: ${account.optString("gender", "Not set")} • Created: ${account.optString("createdAt", "Unknown")} • Last seen: ${account.optString("lastSeen", "Unknown")}",
                                fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!insight.optBoolean("enabled", false)) {
                                Text("Master switch OFF — profile summary is not available.", fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                            } else if (!insight.optBoolean("consented", false)) {
                                Text("User ne abhi sharing consent nahi diya. Koi profile summary Admin ko visible nahi.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                val profile = insight.optJSONObject("profile") ?: JSONObject()
                                val fields = profile.optJSONObject("fields") ?: JSONObject()
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    selfAwarenessOptions.forEach { (key, label) ->
                                        val value = fields.optString(key)
                                        if (value.isNotBlank()) {
                                            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                                Column(Modifier.widthIn(min = 150.dp, max = 220.dp).padding(9.dp)) {
                                                    Text(label, fontWeight = FontWeight.SemiBold, fontSize = 10.sp)
                                                    Text(value, fontSize = 10.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                                Text("User-entered only • Updated: ${profile.optString("updatedAt")} • No private-chat analysis or personality inference.",
                                    fontSize = 9.sp, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                } ?: Text("Self-awareness summary is not loaded for this user.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
