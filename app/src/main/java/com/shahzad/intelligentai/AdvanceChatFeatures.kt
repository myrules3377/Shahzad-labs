package com.shahzad.intelligentai

import android.net.Uri
import java.io.ByteArrayOutputStream
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
internal fun AdvanceChatFeaturesPanel(
    vault: SecureVault,
    baseUrl: String,
    token: String,
    userId: String,
    chatId: String,
    members: List<String>,
    recentMessages: List<Pair<String, String>>,
    unreadMessages: List<Pair<String, String>>,
    currentDraft: String,
    onDraft: (String) -> Unit,
    onClose: () -> Unit,
    onIconChanged: (String) -> Unit,
    onLockChanged: () -> Unit,
    features: JSONObject
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var settings by remember(chatId) { mutableStateOf(JSONObject()) }
    var loading by remember(chatId) { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var aiPrompt by remember { mutableStateOf("") }
    var translationLanguage by remember { mutableStateOf("Roman Urdu") }
    var aiResult by remember { mutableStateOf("") }
    var aiBusy by remember { mutableStateOf(false) }
    var pendingAiAction by remember { mutableStateOf("") }
    var showAiConsent by remember { mutableStateOf(false) }
    var showLockSetup by remember { mutableStateOf(false) }
    var lockPin by remember { mutableStateOf("") }
    var reportReason by remember { mutableStateOf("") }
    var blockedUsers by remember { mutableStateOf(org.json.JSONArray()) }
    var showReport by remember { mutableStateOf(false) }
    var selectedWallpaper by remember(chatId) { mutableStateOf(vault.get("hub_chat_wallpaper_" + chatId) ?: "Deep Emerald Night") }
    var selectedIcon by remember(chatId) { mutableStateOf(vault.get("hub_chat_icon_" + chatId) ?: "💬") }
    var customIcon by remember { mutableStateOf("") }
    var pendingAttachmentUri by remember { mutableStateOf<Uri?>(null) }
    var pendingWallpaperUri by remember { mutableStateOf<Uri?>(null) }
    val aiEnabled = features.optBoolean("chat_ai_tools", true)
    val linkSafetyEnabled = features.optBoolean("chat_link_safety", true)
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pendingAttachmentUri = uri; pendingAiAction = "file"; showAiConsent = true }
    }
    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            pendingWallpaperUri = uri
            vault.put("hub_chat_wallpaper_uri_" + chatId, uri.toString())
            status = "Custom wallpaper save ho gaya."
        }
    }

    LaunchedEffect(chatId, baseUrl, token) {
        loading = true
        runCatching { HubApi.chatSettings(baseUrl, token, chatId) }
            .onSuccess { settings = it; status = "" }
            .onFailure { status = it.message ?: "Chat settings load nahi huin." }
        runCatching { blockedUsers = HubApi.blockedUsers(baseUrl, token) }
        loading = false
    }

    fun updateSetting(pinned: Boolean? = null, mutedUntil: String? = null, locked: Boolean? = null, disappearingSeconds: Int? = null) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                settings = HubApi.updateChatSettings(baseUrl, token, chatId,
                    pinned = pinned, mutedUntil = mutedUntil, locked = locked,
                    disappearingSeconds = disappearingSeconds)
                status = "Chat setting save ho gayi."
            } catch (e: Exception) {
                status = e.message ?: "Setting save nahi hui."
            } finally { busy = false }
        }
    }

    fun requestAi(action: String) {
        pendingAiAction = action
        showAiConsent = true
    }

    fun executeAi() {
        val apiKey = vault.get("agent_key").orEmpty()
        if (apiKey.isBlank()) {
            status = "Gemini API key Not Set hai. Admin API Vault mein Agent & Text API key add karein."
            showAiConsent = false
            return
        }
        if (pendingAiAction == "unread" && unreadMessages.isEmpty()) {
            aiResult = "Abhi koi unread message nahi mila."
            showAiConsent = false
            return
        }
        val sourceMessages = if (pendingAiAction == "unread") unreadMessages else recentMessages
        val contextText = if (pendingAiAction == "file") "" else sourceMessages.takeLast(35).joinToString("\n") { pair ->
            (if (pair.first == userId) "Me" else "Contact " + pair.first) + ": " + pair.second.take(1600)
        }
        val actionPrompt = when (pendingAiAction) {
            "summary" -> "Summarize this chat in clear Roman Urdu. Separate decisions, important facts and pending actions. Do not invent details."
            "translate" -> "Translate the recent messages into " + translationLanguage + ". Preserve sender labels and meaning."
            "quick" -> "Suggest three short, respectful and context-aware replies in Roman Urdu. Return only three numbered options."
            "unread" -> "Create an unread catch-up summary in Roman Urdu. Highlight what changed and what needs a reply."
            "polish" -> "Improve the user's draft for grammar, clarity and respectful tone. Preserve the original meaning. Return only the revised draft."
            "reminders" -> "Find explicit dates, deadlines and action items in the chat. Return a short list. Do not invent dates."
            "ask" -> "Answer the user's question using only the chat context. If context does not contain the answer, say so."
            "file" -> "Answer the user's question about the attached image, document or audio. For audio, transcribe and summarize speech accurately. Do not guess."
            else -> "Help with this chat context in Roman Urdu."
        }
        val draft = if (pendingAiAction == "polish" || pendingAiAction == "ask" || pendingAiAction == "file") aiPrompt.ifBlank { currentDraft } else currentDraft
        val prompt = actionPrompt + "\n\nUSER DRAFT / QUESTION:\n" + draft + "\n\nCHAT CONTEXT:\n" + contextText
        showAiConsent = false
        aiBusy = true
        scope.launch {
            try {
                val uri = pendingAttachmentUri
                val bytes = uri?.let { selected ->
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(selected)?.use { input ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            var total = 0
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= 15 * 1024 * 1024) { "AI attachment 15 MB se chhoti honi chahiye." }
                                output.write(buffer, 0, count)
                            }
                            output.toByteArray()
                        }
                    }
                }
                val mime = uri?.let { context.contentResolver.getType(it) }
                aiResult = GeminiClient.ask(
                    apiKey = apiKey,
                    model = vault.get("agent_model").orEmpty(),
                    prompt = prompt,
                    responseLanguage = "Roman Urdu",
                    backupModels = listOf("agent_backup_model_1", "agent_backup_model_2", "agent_backup_model_3")
                        .mapNotNull { vault.get(it)?.takeIf(String::isNotBlank) },
                    attachmentMimeType = mime,
                    attachmentBytes = bytes
                )
                if (pendingAiAction == "reminders") vault.put("hub_reminders_" + userId, aiResult)
                pendingAttachmentUri = null
                status = "Gemini response ready."
            } catch (e: Exception) {
                status = e.message ?: "Gemini request failed."
            } finally { aiBusy = false }
        }
    }

    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("CHAT & COMMUNITY • VIP CONTROLS", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = onClose) { Text("Close") }
            }
            Text("Privacy controls", fontWeight = FontWeight.Bold)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Pin chat", fontWeight = FontWeight.SemiBold)
                    Text("Pinned chats list mein upar rahengi.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = settings.optBoolean("pinned", false), enabled = !busy && !loading,
                    onCheckedChange = { updateSetting(pinned = it) })
            }
            Text("Mute notifications", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("1 hour" to 60, "8 hours" to 480, "1 week" to 10080).forEach { pair ->
                    OutlinedButton(enabled = !busy, onClick = {
                        updateSetting(mutedUntil = java.time.Instant.now().plusSeconds(pair.second * 60L).toString())
                    }) { Text(pair.first, fontSize = 10.sp) }
                }
                OutlinedButton(enabled = !busy, onClick = { updateSetting(mutedUntil = "") }) { Text("Off", fontSize = 10.sp) }
            }
            Text("Disappearing messages", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Off" to 0, "1h" to 3600, "1d" to 86400, "7d" to 604800, "30d" to 2592000).forEach { pair ->
                    FilterChip(selected = settings.optInt("disappearingSeconds", 0) == pair.second,
                        onClick = { updateSetting(disappearingSeconds = pair.second) }, label = { Text(pair.first, fontSize = 10.sp) })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Chat lock (PIN)", fontWeight = FontWeight.SemiBold)
                    Text(if (vault.has("hub_chat_lock_pin_" + chatId)) "Local PIN is configured." else "Set a private PIN for this chat.",
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { showLockSetup = true }) { Text("Set PIN") }
            }
            HorizontalDivider()
            Text("Safety", fontWeight = FontWeight.Bold)
            members.filter { it != userId }.forEach { contact ->
                Text("VIP ID: " + contact, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                HubApi.blockUser(baseUrl, token, chatId, contact)
                                blockedUsers = HubApi.blockedUsers(baseUrl, token)
                                status = "VIP ID " + contact + " block ho gayi."
                            } catch (e: Exception) { status = e.message ?: "Block request failed." }
                            finally { busy = false }
                        }
                    }) { Text("Block") }
                    OutlinedButton(onClick = { showReport = true; reportReason = "" }) { Text("Report") }
                }
            }
            if (blockedUsers.length() > 0) {
                Text("Blocked VIP IDs", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                for (index in 0 until blockedUsers.length()) {
                    val blocked = blockedUsers.optJSONObject(index) ?: continue
                    val blockedId = blocked.optString("userId")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(blocked.optString("displayName", "User") + " • " + blockedId, fontSize = 11.sp)
                        TextButton(onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    HubApi.unblockUser(baseUrl, token, blockedId)
                                    blockedUsers = HubApi.blockedUsers(baseUrl, token)
                                    status = "VIP ID unblock ho gayi."
                                } catch (e: Exception) { status = e.message ?: "Unblock request failed." }
                                finally { busy = false }
                            }
                        }) { Text("Unblock") }
                    }
                }
            }
            if (linkSafetyEnabled) Text("Link safety: unknown shortened links, non-HTTPS pages aur unexpected login/payment requests ko open karne se pehle verify karein.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Text("Gemini AI tools", fontWeight = FontWeight.Bold)
            Text(if (aiEnabled) "AI features ke liye Agent & Text API key chahiye. Recent decrypted chat text Google Gemini ko bhejne se pehle har request par permission li jayegi. Agent sirf draft banata hai; aapke Send button ke baghair message nahi bhejta." else "Gemini chat tools Admin ne OFF kiye hue hain.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Translation language", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("Roman Urdu", "Urdu", "English", "Hindi").forEach { language ->
                    FilterChip(selected = translationLanguage == language, onClick = { translationLanguage = language },
                        label = { Text(language, fontSize = 9.sp) })
                }
            }
            OutlinedTextField(aiPrompt, { aiPrompt = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text("@AI question / draft") }, minLines = 2, maxLines = 4)
            val aiActions = listOf(
                "summary" to "Summarize chat",
                "translate" to "Translate messages",
                "quick" to "Gemini quick replies",
                "unread" to "Unread catch-up",
                "polish" to "Polish draft",
                "reminders" to "Detect reminders",
                "ask" to "@AI ask"
            )
            aiActions.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { pair ->
                        OutlinedButton(onClick = { requestAi(pair.first) }, modifier = Modifier.weight(1f), enabled = !aiBusy && aiEnabled) {
                            Text(pair.second, fontSize = 10.sp)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            OutlinedButton(enabled = aiEnabled && !aiBusy, onClick = { attachmentPicker.launch(arrayOf("image/*", "application/pdf", "text/plain", "audio/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Ask Gemini about image / file") }
            if (aiBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (aiResult.isNotBlank()) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(aiResult, fontSize = 12.sp)
                        Button(onClick = { onDraft(aiResult); status = "AI text draft mein add ho gaya." }) { Text("Use as message draft") }
                    }
                }
            }
            HorizontalDivider()
            Text("Chat appearance", fontWeight = FontWeight.Bold)
            Text("VIP wallpapers", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            OutlinedButton(onClick = { wallpaperPicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Add More • choose wallpaper") }
            pendingWallpaperUri?.let { coil.compose.AsyncImage(model = it, contentDescription = "Chat wallpaper preview", modifier = Modifier.fillMaxWidth().height(100.dp)) }
            listOf("Deep Emerald Night", "Gold Geometric Dark", "Pitch AMOLED Stealth",
                "Royal Olive Mist", "Midnight Grid", "Velvet Gold").chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { name ->
                        FilterChip(selected = selectedWallpaper == name, onClick = {
                            selectedWallpaper = name
                            vault.put("hub_chat_wallpaper_" + chatId, name)
                            status = "Chat wallpaper selection save ho gayi."
                        }, label = { Text(name, fontSize = 9.sp) })
                    }
                }
            }
            Text("Custom chat icon", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("💬", "👥", "⭐", "📚", "🛡️", "🌙", "💎", "🚀").forEach { icon ->
                    FilterChip(selected = selectedIcon == icon, onClick = {
                        selectedIcon = icon
                        vault.put("hub_chat_icon_" + chatId, icon)
                        onIconChanged(icon)
                    }, label = { Text(icon) })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(customIcon, { customIcon = it.take(8) }, modifier = Modifier.weight(1f), label = { Text("Custom icon") }, singleLine = true)
                Button(enabled = customIcon.isNotBlank(), onClick = { selectedIcon = customIcon; vault.put("hub_chat_icon_" + chatId, customIcon); onIconChanged(customIcon); customIcon = "" }) { Text("Add More") }
            }
            Text("Voice transcription: chat microphone supported devices par Android on-device speech recognition prefer karta hai; warna installed Android speech service use hoti hai. AI summary ke liye text Gemini ko tabhi bheja jayega jab aap consent dein.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (status.isNotBlank()) Text(status, fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
        }
    }

    if (showAiConsent) {
        AlertDialog(
            onDismissRequest = { showAiConsent = false },
            title = { Text("Send chat context to Gemini?") },
            text = { Text(if (pendingAiAction == "file") "Selected image/document/audio Google Gemini API ko bheja jayega. Is request mein attachment end-to-end encrypted nahi rehti. Sirf tab Continue karein jab aap agree karte hain." else "Recent decrypted chat text Google Gemini API ko bheja jayega. Yeh content Gemini ko bhejne ke dauran end-to-end encrypted nahi rehta. Sirf tab Continue karein jab aap agree karte hain.") },
            confirmButton = { Button(onClick = { executeAi() }) { Text("Continue") } },
            dismissButton = { TextButton(onClick = { showAiConsent = false }) { Text("Cancel") } }
        )
    }
    if (showLockSetup) {
        AlertDialog(
            onDismissRequest = { showLockSetup = false; lockPin = "" },
            title = { Text("Set chat PIN") },
            text = {
                OutlinedTextField(lockPin, { lockPin = it.filter(Char::isDigit).take(8) },
                    label = { Text("4–8 digit PIN") }, singleLine = true)
            },
            confirmButton = {
                Button(enabled = lockPin.length in 4..8, onClick = {
                    vault.put("hub_chat_lock_pin_" + chatId, lockPin)
                    updateSetting(locked = true)
                    onLockChanged()
                    lockPin = ""
                    showLockSetup = false
                    status = "Chat PIN encrypted Vault mein save ho gaya."
                }) { Text("Save PIN") }
            },
            dismissButton = { TextButton(onClick = { showLockSetup = false; lockPin = "" }) { Text("Cancel") } }
        )
    }
    if (showReport) {
        AlertDialog(
            onDismissRequest = { showReport = false },
            title = { Text("Report VIP ID") },
            text = { OutlinedTextField(reportReason, { reportReason = it.take(500) }, label = { Text("Reason") }, minLines = 2) },
            confirmButton = {
                Button(enabled = reportReason.trim().length >= 3, onClick = {
                    val target = members.firstOrNull { it != userId } ?: return@Button
                    busy = true
                    scope.launch {
                        try {
                            HubApi.reportUser(baseUrl, token, chatId, target, reportReason.trim())
                            status = "Report submit ho gayi."
                            showReport = false
                        } catch (e: Exception) { status = e.message ?: "Report submit nahi hui." }
                        finally { busy = false }
                    }
                }) { Text("Submit report") }
            },
            dismissButton = { TextButton(onClick = { showReport = false }) { Text("Cancel") } }
        )
    }
}
