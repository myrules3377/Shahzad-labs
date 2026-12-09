package com.shahzad.intelligentai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Local-only heuristic. It inspects draft text on-device and never uploads the URL or message.
 * A positive result is a warning signal, not proof that a destination is malicious.
 */
internal object LinkRiskDetector {
    fun signalCount(text: String): Int {
        val urls = Regex("(?i)(https?://[^\\s]+|www\\.[^\\s]+)").findAll(text).map { it.value.trimEnd('.', ',', ')', ']', '}') }.toList()
        var score = 0
        urls.forEach { raw ->
            val value = raw.lowercase()
            if (value.startsWith("http://")) score += 1
            if (listOf("bit.ly", "tinyurl.com", "t.co/", "is.gd", "cutt.ly", "rb.gy").any { it in value }) score += 2
            if ("xn--" in value) score += 2
            if (Regex("https?://(?:\\d{1,3}\\.){3}\\d{1,3}").containsMatchIn(value)) score += 2
            if (Regex("https?://[^/]+@").containsMatchIn(value)) score += 1
        }
        return score.coerceAtMost(5)
    }
}

internal enum class ModuleAvailability { READY, NOT_CONFIGURED, UNVERIFIED, ERROR }

internal data class RoadmapModuleStatus(
    val module: String,
    val availability: ModuleAvailability,
    val detail: String
)

internal data class AgentSendApproval(
    val recipientVipId: String,
    val translatedText: String,
    val requiresExplicitConfirmation: Boolean = true
) {
    fun maySend(userConfirmed: Boolean): Boolean =
        recipientVipId.matches(Regex("^\\d{7}$")) &&
            translatedText.isNotBlank() && userConfirmed
}

/** FCM SDK is deliberately behind an adapter until the Firebase app configuration is verified. */
internal fun interface PushTokenProvider {
    suspend fun currentToken(): String?
}

internal object UnconfiguredPushTokenProvider : PushTokenProvider {
    override suspend fun currentToken(): String? = null
}

/** Provider contract for real FCM delivery; Firebase project credentials and Android SDK setup are required. */
internal interface PushDeliveryProvider : PushTokenProvider {
    suspend fun registerCurrentDevice(baseUrl: String, accessToken: String): Boolean
}

/** Edge Neural speech provider contract. Device TTS remains the offline fallback until a licensed endpoint is configured. */
internal interface EdgeNeuralVoiceProvider {
    val availability: ModuleAvailability
    suspend fun speak(text: String, languageTag: String)
}

internal object UnconfiguredEdgeNeuralVoiceProvider : EdgeNeuralVoiceProvider {
    override val availability = ModuleAvailability.NOT_CONFIGURED
    override suspend fun speak(text: String, languageTag: String) {
        throw IllegalStateException("Edge Neural voice endpoint and access credentials are not configured.")
    }
}

/** Automatic message translation provider contract; callers must obtain user consent before sending message content. */
internal interface AutoTranslationProvider {
    suspend fun translate(text: String, targetLanguage: String): String
}

internal object UnconfiguredAutoTranslationProvider : AutoTranslationProvider {
    override suspend fun translate(text: String, targetLanguage: String): String {
        throw IllegalStateException("Automatic translation provider is not configured.")
    }
}

/** WebRTC signaling/media implementation remains a replaceable adapter; no fake call state is reported. */
internal data class WebRtcCallRequest(
    val callId: String,
    val peerVipId: String,
    val videoEnabled: Boolean,
    val state: ModuleAvailability = ModuleAvailability.UNVERIFIED
)

internal interface WebRtcCallEngine {
    suspend fun startCall(request: WebRtcCallRequest): String
    suspend fun endCall(callId: String)
}

internal object UnconfiguredWebRtcCallEngine : WebRtcCallEngine {
    override suspend fun startCall(request: WebRtcCallRequest): String =
        throw IllegalStateException("WebRTC signaling, STUN/TURN and Firebase/Worker call relay are not configured.")
    override suspend fun endCall(callId: String) = Unit
}

internal enum class AutoTranslationMode { OFF, MANUAL, AUTOMATIC }

internal data class AutoTranslationConfiguration(
    val mode: AutoTranslationMode = AutoTranslationMode.MANUAL,
    val targetLanguage: String = "Roman Urdu"
)

internal data class DecoyPinConfiguration(
    val enabled: Boolean = false,
    val configured: Boolean = false,
    val workspaceStyle: String = "sample"
)

/** Isolated local-only decoy workspace. It never receives SecureVault, account, or network data. */
@Composable
internal fun DecoyWorkspaceScreen(workspaceStyle: String, onExit: () -> Unit) {
    val sampleMode = workspaceStyle != "blank"
    Column(
        Modifier.fillMaxSize().padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Shahzad premium", fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("Private workspace", color = AdvanceChatTheme.SecondaryText, fontSize = 12.sp)
        if (sampleMode) {
            Text("Chats", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            listOf(
                "Ahsan" to "Kal class ka time confirm kar dena.",
                "Family Group" to "Theek hai, phir weekend par milte hain.",
                "Study Notes" to "Physics ke notes save kar liye."
            ).forEach { (name, message) ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AdvanceChatTheme.Card)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(name, fontWeight = FontWeight.SemiBold, color = AdvanceChatTheme.White)
                        Text(message, color = AdvanceChatTheme.SecondaryText, fontSize = 12.sp)
                        Text("Sample • local demo", color = AdvanceChatTheme.Gold, fontSize = 9.sp)
                    }
                }
            }
        } else {
            Text("No conversations", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text("This workspace is empty.", color = AdvanceChatTheme.SecondaryText, fontSize = 12.sp)
        }
        Spacer(Modifier.weight(1f))
        Text("Demo workspace • no real account data is shown", color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
        OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) {
            Text("Return to PIN screen")
        }
    }
}

@Composable
internal fun VipRoomAccessCard(
    baseUrl: String,
    token: String,
    onRoomOpened: (chatId: String, roomName: String, expiresAt: String, serverNow: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var roomName by remember { mutableStateOf("Red Room") }
    var roomCode by remember { mutableStateOf("") }
    var createdCode by remember { mutableStateOf("") }
    var createdChatId by remember { mutableStateOf("") }
    var createdName by remember { mutableStateOf("") }
    var createdExpiresAt by remember { mutableStateOf("") }
    var createdServerNow by remember { mutableStateOf("") }
    var expiryChoice by remember { mutableStateOf("30 minutes") }
    var customMinutes by remember { mutableStateOf("30") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val expiryOptions = listOf("30 minutes" to 30, "1 hour" to 60, "2 hours" to 120, "20 hours" to 1200)
    val durationMinutes = expiryOptions.firstOrNull { it.first == expiryChoice }?.second
        ?: customMinutes.toIntOrNull()?.takeIf { it in 1..43200 }

    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = AdvanceChatTheme.Card),
        border = AdvanceChatTheme.GoldBorder) {
        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("RED ROOM • TEMPORARY CHAT", color = AdvanceChatTheme.Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("Choose an expiry before creating the room. The server blocks room access and message operations after expiry.",
                color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
            OutlinedTextField(roomName, { roomName = it.take(48) }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, label = { Text("Room name") })
            Text("Expiry duration", color = AdvanceChatTheme.White, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                expiryOptions.forEach { (label, _) ->
                    FilterChip(selected = expiryChoice == label, onClick = { expiryChoice = label },
                        label = { Text(label, fontSize = 9.sp) })
                }
            }
            FilterChip(selected = expiryChoice == "Custom", onClick = { expiryChoice = "Custom" },
                label = { Text("Custom duration") })
            if (expiryChoice == "Custom") {
                OutlinedTextField(customMinutes, { customMinutes = it.filter(Char::isDigit).take(5) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Custom duration in minutes (1–43200)") })
            }
            Button(enabled = !busy && token.isNotBlank() && durationMinutes != null,
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val result = HubApi.createVipRoom(baseUrl, token, roomName, durationMinutes!!, null, 20)
                            createdCode = result.optString("roomCode")
                            createdChatId = result.optString("chatId")
                            createdName = result.optString("name", roomName)
                            createdExpiresAt = result.optString("expiresAt")
                            createdServerNow = result.optString("serverNow")
                            status = "Red Room created. Share the one-time code privately."
                        } catch (e: Exception) { status = e.message ?: "Red Room create nahi hua." }
                        finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Create Red Room") }
            if (createdCode.isNotBlank()) {
                Surface(color = AdvanceChatTheme.ChatBackground, shape = RoundedCornerShape(10.dp)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("ONE-TIME ROOM CODE", color = AdvanceChatTheme.Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(createdCode, color = AdvanceChatTheme.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                        Text("Expires: $createdExpiresAt", color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { clipboard.setText(AnnotatedString(createdCode)) }) { Text("Copy code") }
                            TextButton(onClick = { onRoomOpened(createdChatId, createdName, createdExpiresAt, createdServerNow) }) { Text("Open room") }
                        }
                    }
                }
            }
            HorizontalDivider(color = AdvanceChatTheme.Gold.copy(alpha = 0.25f))
            OutlinedTextField(roomCode, { roomCode = it.filter(Char::isDigit).take(6) },
                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Enter 6-digit room code") })
            OutlinedButton(enabled = !busy && roomCode.length == 6 && token.isNotBlank(),
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val result = HubApi.joinVipRoom(baseUrl, token, roomCode)
                            roomCode = ""
                            val chatId = result.optString("chatId")
                            val name = result.optString("name", "Red Room")
                            val expiresAt = result.optString("expiresAt")
                            status = "Red Room joined."
                            onRoomOpened(chatId, name, expiresAt, result.optString("serverNow"))
                        } catch (e: Exception) { status = e.message ?: "Red Room join nahi hua." }
                        finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Join Red Room") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (status.isNotBlank()) Text(status, color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
        }
    }
}
