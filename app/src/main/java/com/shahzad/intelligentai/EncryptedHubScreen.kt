package com.shahzad.intelligentai

import android.app.Activity
import android.view.WindowManager
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import android.app.PendingIntent
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private object HubBackgroundScope {
    // Process-lifetime scope: screen recomposition/navigation does not cancel queued sends.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

private fun parseHubTimestampMillis(raw: String): Long {
    val value = raw.trim()
    require(value.isNotEmpty()) { "Message timestamp is empty." }
    val instant = runCatching { java.time.Instant.parse(value) }.getOrNull()
        ?: runCatching { java.time.OffsetDateTime.parse(value).toInstant() }.getOrNull()
        ?: runCatching {
            val formatter = java.time.format.DateTimeFormatterBuilder()
                .appendPattern("yyyy-MM-dd HH:mm:ss")
                .optionalStart()
                .appendFraction(java.time.temporal.ChronoField.NANO_OF_SECOND, 0, 9, true)
                .optionalEnd()
                .toFormatter(Locale.US)
            java.time.LocalDateTime.parse(value, formatter).toInstant(java.time.ZoneOffset.UTC)
        }.getOrNull()
        ?: throw IllegalArgumentException("Unsupported UTC message timestamp: $raw")
    return instant.toEpochMilli()
}

private fun formatHubTimestamp(raw: String): String {
    val date = Date(parseHubTimestampMillis(raw))
    return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(date)
}

private fun isHubTransientFailure(error: Throwable): Boolean = when (error) {
    is IOException -> true
    is HubApiException -> error.statusCode == 408 || error.statusCode == 425 ||
        error.statusCode == 429 || error.statusCode >= 500
    else -> false
}

private data class HubConversation(val id: String, val members: List<String>, val createdAt: String, val type: String = "DIRECT", val name: String = "", val icon: String = "👥", val pinned: Boolean = false, val mutedUntil: String? = null, val locked: Boolean = false, val disappearingSeconds: Int = 0, val role: String = "Member", val description: String = "")
private data class HubUiMessage(
    val id: String,
    val authorId: String,
    val text: String,
    val createdAt: String,
    val fileId: String? = null,
    val fileName: String? = null,
    val starred: Boolean = false,
    val readCount: Int = 0,
    val recipientCount: Int = 0,
    val unread: Boolean = false,
    val deliveryStatus: String = "Sent",
    val deliveryError: String = "",
    val mimeType: String = ""
)
private data class HubUiStatus(
    val id: String,
    val ownerId: String,
    val text: String,
    val createdAt: String,
    val mediaPath: String? = null,
    val mediaMime: String = "",
    val mediaName: String = "",
    val viewedByMe: Boolean = false,
    val viewCount: Int = 0
)
private data class HubContact(val id: String, val name: String)
private data class HubChannelPost(
    val id: String,
    val author: String,
    val text: String = "",
    val mediaAttachment: Boolean = false,
    val mimeType: String = "",
    val originalName: String = ""
)

private data class HubPendingMessage(val id: String, val text: String, val createdAt: String, val status: String, val error: String = "")

private fun hubPendingKey(userId: String, chatId: String) = "hub_pending_${userId}_${chatId}"
private fun loadHubPending(vault: SecureVault, userId: String, chatId: String): List<HubPendingMessage> {
    val rows = runCatching { JSONArray(vault.get(hubPendingKey(userId, chatId)) ?: "[]") }.getOrElse { JSONArray() }
    return (0 until rows.length()).mapNotNull { i -> rows.optJSONObject(i)?.let { row ->
        HubPendingMessage(row.optString("id").removePrefix("local-"), row.optString("text"), row.optString("createdAt"), row.optString("status", "Pending"), row.optString("error"))
    } }.filter { it.id.isNotBlank() && it.text.isNotBlank() }
}
private fun saveHubPending(vault: SecureVault, userId: String, chatId: String, rows: List<HubPendingMessage>) {
    val json = JSONArray()
    rows.forEach { json.put(JSONObject().put("id", it.id).put("text", it.text).put("createdAt", it.createdAt).put("status", it.status).put("error", it.error)) }
    check(vault.putSync(hubPendingKey(userId, chatId), json.toString())) {
        "Secure offline message queue could not be saved. The message was not sent."
    }
}

private fun hubPendingActionsKey(userId: String) = "hub_pending_actions_$userId"
private fun loadHubPendingActions(vault: SecureVault, userId: String): List<HubPendingAction> =
    HubPendingActionCodec.decode(vault.get(hubPendingActionsKey(userId)))

private fun saveHubPendingActions(vault: SecureVault, userId: String, rows: List<HubPendingAction>) {
    check(vault.putSync(hubPendingActionsKey(userId), HubPendingActionCodec.encode(rows))) {
        "Secure management queue could not be saved. The action was not sent."
    }
}
private fun removeHubPendingAction(vault: SecureVault, userId: String, actionId: String) {
    saveHubPendingActions(vault, userId, loadHubPendingActions(vault, userId).filterNot { it.id == actionId })
}
private fun updateHubPendingActionError(vault: SecureVault, userId: String, actionId: String, message: String) {
    saveHubPendingActions(vault, userId, loadHubPendingActions(vault, userId).map {
        if (it.id == actionId) it.copy(error = message.take(180)) else it
    })
}
private suspend fun executeHubPendingAction(baseUrl: String, token: String, action: HubPendingAction) {
    val payload = JSONObject(action.payload)
    when (action.kind) {
        "GROUP_DETAILS" -> HubApi.updateGroupDetails(baseUrl, token, action.chatId,
            payload.optString("name"), payload.optString("icon"), payload.optString("description"))
        "GROUP_ADD_MEMBERS" -> {
            val ids = payload.optJSONArray("userIds") ?: JSONArray()
            HubApi.addGroupMembers(baseUrl, token, action.chatId, (0 until ids.length()).map { ids.getString(it) })
        }
        "GROUP_REMOVE_MEMBER" -> HubApi.removeGroupMember(baseUrl, token, action.chatId, payload.optString("userId"))
        "GROUP_APPOINT_ADMIN" -> HubApi.updateGroupAdmin(baseUrl, token, action.chatId, payload.optString("userId"), true)
        "GROUP_REMOVE_ADMIN" -> HubApi.updateGroupAdmin(baseUrl, token, action.chatId, payload.optString("userId"), false)
        "GROUP_REVOKE_INVITE" -> HubApi.revokeGroupInvite(baseUrl, token, action.chatId)
        "CHANNEL_VISIBILITY" -> HubApi.updateChannelMemberVisibility(baseUrl, token, action.chatId, payload.optString("visibility"))
        "CHANNEL_LEADERS" -> {
            val ids = payload.optJSONArray("leaderIds") ?: JSONArray()
            HubApi.updateChannelLeaders(baseUrl, token, action.chatId, (0 until ids.length()).map { ids.getString(it) })
        }
        "CHANNEL_MINI_LEADERS" -> {
            val ids = payload.optJSONArray("userIds") ?: JSONArray()
            val parentId = payload.optString("parentId").takeIf { it.isNotBlank() }
            HubApi.updateChannelMiniLeaders(baseUrl, token, action.chatId, parentId, (0 until ids.length()).map { ids.getString(it) })
        }
        else -> throw IllegalArgumentException("Unsupported pending management action.")
    }
}

private fun savedHubContacts(vault: SecureVault, userId: String): List<HubContact> {
    val json = runCatching { JSONArray(vault.get("hub_contacts_$userId") ?: "[]") }.getOrElse { JSONArray() }
    return (0 until json.length()).mapNotNull { i ->
        json.optJSONObject(i)?.let { HubContact(it.optString("id"), it.optString("name")) }
    }.filter { it.id.matches(Regex("^\\d{7}$")) && it.name.isNotBlank() }
}

private fun saveHubContacts(vault: SecureVault, userId: String, contacts: List<HubContact>) {
    val json = JSONArray()
    contacts.distinctBy { it.id }.forEach { json.put(JSONObject().put("id", it.id).put("name", it.name)) }
    vault.put("hub_contacts_$userId", json.toString())
}

@Composable
private fun HubStatusVideo(path: String, delayAutoplayForStatus: Boolean = false) {
    val context = LocalContext.current
    var compact by remember(path) { mutableStateOf(false) }
    var fullscreen by remember(path) { mutableStateOf(false) }
    var playing by remember(path) { mutableStateOf(false) }
    var playerError by remember(path) { mutableStateOf("") }
    val player = remember(path) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
            volume = 0f
            prepare()
            playWhenReady = !delayAutoplayForStatus
            if (!delayAutoplayForStatus) play()
        }
    }
    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                playerError = "Video is not playable on this device."
                playing = false
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.release() }
    }
    LaunchedEffect(player) {
        while (true) {
            playing = player.isPlaying
            kotlinx.coroutines.delay(400)
        }
    }
    LaunchedEffect(path, delayAutoplayForStatus) {
        if (delayAutoplayForStatus) {
            kotlinx.coroutines.delay(3_000)
            if (!fullscreen && !player.isPlaying) player.play()
        }
    }
    LaunchedEffect(path) {
        kotlinx.coroutines.delay(120_000)
        if (!fullscreen) compact = true
    }
    fun openWithSound() {
        compact = false
        fullscreen = true
        player.volume = 1f
        player.play()
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (compact) {
            Surface(
                modifier = Modifier.fillMaxWidth().height(82.dp).clickable { openWithSound() },
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF10241C),
                border = AdvanceChatTheme.GoldBorder
            ) {
                Row(Modifier.fillMaxSize().padding(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    AndroidView(factory = { PlayerView(it).apply { this.player = player; useController = false } },
                        modifier = Modifier.width(116.dp).fillMaxHeight())
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Video preview", color = AdvanceChatTheme.White, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                        Text("Muted • Tap to open with sound", color = AdvanceChatTheme.SecondaryText, fontSize = 9.sp)
                    }
                    IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Pause or play video", tint = AdvanceChatTheme.Gold)
                    }
                    IconButton(onClick = { openWithSound() }) {
                        Icon(Icons.Default.Fullscreen, contentDescription = "Open video with sound", tint = AdvanceChatTheme.Gold)
                    }
                }
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth().height(210.dp).clickable { openWithSound() },
                shape = RoundedCornerShape(12.dp),
                color = Color.Black
            ) {
                AndroidView(factory = { PlayerView(it).apply { this.player = player; useController = false } },
                    modifier = Modifier.fillMaxSize())
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                    Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Pause or play video", tint = AdvanceChatTheme.Gold)
                }
                Text(
                    when {
                        playing -> "Playing • Muted"
                        delayAutoplayForStatus -> "Muted auto-play after 3 seconds"
                        else -> "Paused"
                    },
                    color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { openWithSound() }) {
                    Icon(Icons.Default.VolumeUp, contentDescription = null, tint = AdvanceChatTheme.Gold)
                    Spacer(Modifier.width(4.dp))
                    Text("Full video + sound", color = AdvanceChatTheme.Gold)
                }
            }
        }
        if (playerError.isNotBlank()) Text(playerError, color = Color(0xFFFFA2A2), fontSize = 10.sp)
    }
    if (fullscreen) {
        Dialog(onDismissRequest = {
            fullscreen = false
            player.volume = 0f
            compact = true
        }) {
            Surface(
                modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp, max = 560.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF07150F),
                border = AdvanceChatTheme.GoldBorder
            ) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Video • Sound On", color = AdvanceChatTheme.GoldHighlight,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            fullscreen = false
                            player.volume = 0f
                            compact = true
                        }) { Text("Close", color = AdvanceChatTheme.White) }
                    }
                    AndroidView(factory = { PlayerView(it).apply { this.player = player; useController = true } },
                        modifier = Modifier.fillMaxWidth().height(320.dp))
                }
            }
        }
    }
}

private fun compressHubImage(context: Context, uri: Uri): ByteArray {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val boundsRead = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
        true
    } ?: false
    require(boundsRead && bounds.outWidth > 0 && bounds.outHeight > 0) { "Selected image valid nahi hai." }
    var sample = 1
    while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 1920) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: throw IllegalStateException("Image decode nahi ho saki.")
    return try {
        ByteArrayOutputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)) { "Image compression fail hui." }
            output.toByteArray()
        }
    } finally { bitmap.recycle() }
}

private fun messageSpeechLocale(text: String): Locale = when {
    Regex("[\\u0600-\\u06FF]").containsMatchIn(text) -> Locale("ur", "PK")
    Regex("[\\u0900-\\u097F]").containsMatchIn(text) -> Locale("hi", "IN")
    else -> Locale.US
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EncryptedHubScreen(vault: SecureVault, userId: String, accessToken: String?, onBack: () -> Unit = {}, initialChatId: String? = null, initialSenderVipId: String? = null, onNotificationChatOpened: () -> Unit = {}, onOpenPersonalSettings: (String?) -> Unit = {}, onOpenHistory: () -> Unit = {}) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = HubBackgroundScope.scope
    val baseUrl = vault.backendBaseUrl()
    val token = accessToken?.takeIf { it.isNotBlank() }
        ?: vault.get("account_${userId}_access_token").orEmpty()
        .ifBlank { vault.get("session_access_token").orEmpty() }

    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var uploadingFileName by remember { mutableStateOf("") }
    var contactId by remember { mutableStateOf("") }
    var contactName by remember { mutableStateOf("") }
    var contactConfirmed by remember { mutableStateOf(false) }
    var showNewContact by remember { mutableStateOf(false) }
    var showNewGroup by remember { mutableStateOf(false) }
    var groupName by remember { mutableStateOf("") }
    var selectedGroupIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var groupIcon by remember { mutableStateOf("👥") }
    var showNewChannel by remember { mutableStateOf(false) }
    var channelName by remember { mutableStateOf("") }
    var channelDescription by remember { mutableStateOf("") }
    var channelIcon by remember { mutableStateOf("📢") }
    var channels by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedChannel by remember { mutableStateOf<JSONObject?>(null) }
    var channelPostText by remember { mutableStateOf("") }
    var channelPosts by remember { mutableStateOf<List<HubChannelPost>>(emptyList()) }
    var channelMediaUri by remember { mutableStateOf<Uri?>(null) }
    var channelMediaName by remember { mutableStateOf("") }
    var channelMediaMime by remember { mutableStateOf("") }
    var channelMediaPreviews by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var leadershipSummary by remember { mutableStateOf<List<String>>(emptyList()) }
    var leaderIdsInput by remember { mutableStateOf("") }
    var miniLeaderIdsInput by remember { mutableStateOf("") }
    var miniLeaderParentIdInput by remember { mutableStateOf("") }
    var transferOwnerIdInput by remember { mutableStateOf("") }
    var contacts by remember { mutableStateOf(savedHubContacts(vault, userId)) }
    var directoryUsers by remember { mutableStateOf<List<HubContact>>(emptyList()) }
    var statusMediaUri by remember { mutableStateOf<Uri?>(null) }
    var statusMediaName by remember { mutableStateOf("") }
    var statusMediaMime by remember { mutableStateOf("") }
    var messageText by remember { mutableStateOf("") }
    var speechLanguage by remember { mutableStateOf("ur-PK") }
    var speechLanguageMenu by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var activeSpeechMessageId by remember { mutableStateOf<String?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var chats by remember { mutableStateOf<List<HubConversation>>(emptyList()) }
    var selectedChat by remember { mutableStateOf<HubConversation?>(null) }
    var secretRoomChatId by remember { mutableStateOf<String?>(null) }
    var secretRoomExpiresAt by remember { mutableStateOf("") }
    var redRoomRemainingMs by remember { mutableLongStateOf(0L) }
    var redRoomDeadlineElapsedMs by remember { mutableLongStateOf(0L) }
    var screenshotProtectionEnabled by remember { mutableStateOf(true) }
    var messages by remember { mutableStateOf<List<HubUiMessage>>(emptyList()) }
    var messageLoadStatus by remember { mutableStateOf("Messages abhi load nahi huay.") }
    var decryptErrors by remember { mutableIntStateOf(0) }
    var attachmentPreviews by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val messageLoadSequence = remember {
        java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicLong>()
    }
    var saveUnknownVipId by remember { mutableStateOf<String?>(null) }
    var unknownContactName by remember { mutableStateOf("") }
    var statuses by remember { mutableStateOf<List<HubUiStatus>>(emptyList()) }
    var selectedStatusIds by remember { mutableStateOf("") }
    var selectedStatusContactIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showStatusPicker by remember { mutableStateOf(false) }
    var statusViewerSearch by remember { mutableStateOf("") }
    var selectedStatusViewer by remember { mutableStateOf<HubUiStatus?>(null) }
    var statusText by remember { mutableStateOf("") }
    var statusVisibility by remember { mutableStateOf("ALL") }
    var showStatusComposer by remember { mutableStateOf(false) }
    var visibilityMenu by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var reactionComment by remember { mutableStateOf("") }
    var reactionTarget by remember { mutableStateOf<String?>(null) }
    var issueTarget by remember { mutableStateOf<String?>(null) }
    var issueText by remember { mutableStateOf("") }
    var showKeyRestoreDialog by remember { mutableStateOf(false) }
    var keyRestorePassword by remember { mutableStateOf("") }
    var featureFlags by remember { mutableStateOf(JSONObject()) }
    var featureFlagsLoaded by remember { mutableStateOf(false) }
    var uiConfig by remember { mutableStateOf(JSONObject()) }
    var userThemeOverride by remember(userId) { mutableStateOf(vault.get("hub_theme_override_$userId").orEmpty()) }
    var replyTarget by remember { mutableStateOf<HubUiMessage?>(null) }
    var linkGuardPendingText by remember { mutableStateOf("") }
    var linkGuardConfirmedText by remember { mutableStateOf<String?>(null) }
    var showAdvancedFeatures by remember { mutableStateOf(false) }
    var showIntro by remember(userId) { mutableStateOf(vault.get("hub_intro_seen_$userId") != "true") }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showHubMenu by remember { mutableStateOf(false) }
    var showChatMenu by remember { mutableStateOf(false) }
    var activeMessageMenuId by remember { mutableStateOf<String?>(null) }
    var showMessageTranslationLanguages by remember { mutableStateOf(false) }
    var translationTargetMessageId by remember { mutableStateOf<String?>(null) }
    var translatedMessages by remember { mutableStateOf<Map<String, Triple<String, String, String>>>(emptyMap()) }
    var translationErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var translatingMessageId by remember { mutableStateOf<String?>(null) }
    var showRenameContactDialog by remember { mutableStateOf(false) }
    var showGroupManagementDialog by remember { mutableStateOf(false) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    var groupInviteTokenInput by remember { mutableStateOf("") }
    var groupMemberIdInput by remember { mutableStateOf("") }
    var groupAdminIdInput by remember { mutableStateOf("") }
    var groupNameInput by remember { mutableStateOf("") }
    var groupIconInput by remember { mutableStateOf("👥") }
    var groupDescriptionInput by remember { mutableStateOf("") }
    var groupPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var groupPhotoMime by remember { mutableStateOf("image/jpeg") }
    var groupPhotos by remember { mutableStateOf<Map<String, JSONObject>>(emptyMap()) }
    var renameContactName by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("All") }
    var activeBottomTab by remember { mutableStateOf("Chat") }
    var showHubHistory by remember { mutableStateOf(false) }
    var hubHistoryRows by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var showCreateMenu by remember { mutableStateOf(false) }
    var onlineUserIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var typingUserIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var unlockedChatId by remember { mutableStateOf("") }
    var chatUnlockInput by remember { mutableStateOf("") }

    var refresh by remember { mutableIntStateOf(0) }
    var realtimeTick by remember { mutableIntStateOf(0) }
    var serverConnected by remember { mutableStateOf(false) }
    var contactFingerprints by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var trustRefresh by remember { mutableIntStateOf(0) }
    val hubMessageListState = rememberLazyListState()
    var isNearLatestMessage by remember { mutableStateOf(true) }
    var forceScrollToLatest by remember { mutableStateOf(false) }
    val statusViewerCandidates = remember(contacts) {
        contacts.filter { it.id != userId }.distinctBy { it.id }.sortedBy { it.name.lowercase() }
    }

    LaunchedEffect(baseUrl, token) {
        if (baseUrl.isNotBlank() && token.isNotBlank()) {
            while (true) {
                runCatching { HubApi.publicUiConfig(baseUrl, token) }
                    .onSuccess { screenshotProtectionEnabled = it.optBoolean("screenshotProtectionEnabled", true) }
                kotlinx.coroutines.delay(30_000)
            }
        }
    }

    LaunchedEffect(secretRoomExpiresAt, selectedChat?.id) {
        if (secretRoomExpiresAt.isNotBlank() && selectedChat?.id == secretRoomChatId) {
            while (true) {
                val remaining = redRoomDeadlineElapsedMs - SystemClock.elapsedRealtime()
                redRoomRemainingMs = remaining.coerceAtLeast(0L)
                if (remaining <= 0L) {
                    selectedChat = null
                    secretRoomChatId = null
                    secretRoomExpiresAt = ""
                    redRoomDeadlineElapsedMs = 0L
                    messages = emptyList()
                    refresh++
                    realtimeTick++
                    break
                }
                kotlinx.coroutines.delay(1_000L)
            }
        }
    }

    DisposableEffect(context, selectedChat?.id, secretRoomChatId) {
        val window = (context as? Activity)?.window
        val wasSecure = window?.let { (it.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0 } ?: false
        val protectSecretRoom = screenshotProtectionEnabled && selectedChat?.id != null && selectedChat?.id == secretRoomChatId
        if (protectSecretRoom) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (protectSecretRoom && !wasSecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val speechRecognizer = remember(context) {
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else null
    }
    val speechEngine = remember(context) {
        TextToSpeech(context) { status -> ttsReady = status == TextToSpeech.SUCCESS }
    }

    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) { listening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(errorCode: Int) {
                listening = false
                if (errorCode != SpeechRecognizer.ERROR_NO_MATCH &&
                    errorCode != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    Toast.makeText(context, "On-device speech recognition error ($errorCode).", Toast.LENGTH_SHORT).show()
                }
            }
            override fun onResults(results: android.os.Bundle?) {
                listening = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spoken.isNullOrBlank()) messageText = spoken
            }
            override fun onPartialResults(partialResults: android.os.Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) messageText = partial
            }
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        })
        onDispose {
            speechRecognizer?.destroy()
        }
    }

    DisposableEffect(speechEngine) {
        speechEngine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                Handler(Looper.getMainLooper()).post {
                    if (activeSpeechMessageId == utteranceId) activeSpeechMessageId = null
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                Handler(Looper.getMainLooper()).post { activeSpeechMessageId = null }
            }
        })
        onDispose {
            speechEngine.stop()
            speechEngine.shutdown()
        }
    }

    val startVoiceCapture: () -> Unit = {
        val recognizer = speechRecognizer
        if (recognizer == null) {
            Toast.makeText(context, "Is device par offline/on-device speech recognition available nahi hai.", Toast.LENGTH_LONG).show()
        } else {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLanguage)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLanguage)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            runCatching {
                recognizer.startListening(intent)
                listening = true
            }.onFailure {
                listening = false
                Toast.makeText(context, "Speech recognizer start nahi hua: ${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoiceCapture()
        else Toast.makeText(context, "Voice input ke liye microphone permission zaroori hai.", Toast.LENGTH_SHORT).show()
    }
    val groupPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            groupPhotoUri = uri
            groupPhotoMime = context.contentResolver.getType(uri).orEmpty().lowercase()
        }
    }
    val statusMediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            statusMediaUri = uri
            statusMediaMime = context.contentResolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
            statusMediaName = displayFileName(context, uri)
        }
    }
    val channelMediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            channelMediaUri = uri
            channelMediaMime = context.contentResolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
            channelMediaName = displayFileName(context, uri)
        }
    }

    LaunchedEffect(chats, baseUrl, token) {
        if (baseUrl.isBlank() || token.isBlank()) return@LaunchedEffect
        val photos = mutableMapOf<String, JSONObject>()
        chats.filter { it.type == "GROUP" || it.members.size > 2 }.forEach { chat ->
            runCatching { HubApi.groupPhoto(baseUrl, token, chat.id) }.getOrNull()
                ?.takeIf { it.has("imageData") && it.optString("imageData").isNotBlank() }
                ?.let { photos[chat.id] = it }
        }
        groupPhotos = photos
    }

    LaunchedEffect(userId, baseUrl, token, serverConnected) {
        if (baseUrl.isBlank() || token.isBlank() || !serverConnected) return@LaunchedEffect
        val queued = withContext(Dispatchers.IO) { loadHubPendingActions(vault, userId) }
        for (action in queued) {
            try {
                executeHubPendingAction(baseUrl, token, action)
                withContext(Dispatchers.IO) { removeHubPendingAction(vault, userId, action.id) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                withContext(Dispatchers.IO) {
                    updateHubPendingActionError(vault, userId, action.id, e.message ?: "Waiting for connection/server confirmation.")
                }
                break
            }
        }
    }

    LaunchedEffect(userId, baseUrl, token) {
        if (baseUrl.isBlank() || token.isBlank()) return@LaunchedEffect
        runCatching { HubApi.features(baseUrl, token) }
            .onSuccess { featureFlags = it.optJSONObject("features") ?: JSONObject(); featureFlagsLoaded = true }
            .onFailure { if (it is CancellationException) throw it else featureFlagsLoaded = false }

        val cursorKey = "hub_realtime_cursor_$userId"
        var cursor = vault.get(cursorKey)?.toLongOrNull() ?: 0L
        var bootstrap = vault.get(cursorKey).isNullOrBlank()
        val notifiedKey = "hub_notified_message_ids_$userId"
        val notifiedArray = runCatching { JSONArray(vault.get(notifiedKey) ?: "[]") }.getOrElse { JSONArray() }
        val notifiedIds = (0 until notifiedArray.length())
            .map { notifiedArray.optString(it) }.filter { it.isNotBlank() }.toMutableSet()

        while (true) {
            try {
                val result = HubApi.pollRealtime(baseUrl, token, cursor)
                val events = result.optJSONArray("events") ?: JSONArray()
                // On a first login/install, only surface the newest incoming message.
                // Older inbox history remains available in the chat but must not burst-notify.
                val bootstrapMessageId = if (bootstrap) {
                    (0 until events.length()).mapNotNull { events.optJSONObject(it) }
                        .lastOrNull { event ->
                            val message = event.optJSONObject("message")
                            event.optString("type") == "message_created" &&
                                event.optString("chatId") != selectedChat?.id &&
                                message?.optString("authorId").orEmpty().let { it.isNotBlank() && it != userId } &&
                                message?.optString("messageId").orEmpty().isNotBlank()
                        }?.optJSONObject("message")?.optString("messageId").orEmpty()
                } else ""

                var refreshLists = false
                var refreshSelectedChat = false
                for (index in 0 until events.length()) {
                    val event = events.optJSONObject(index) ?: continue
                    cursor = maxOf(cursor, event.optLong("eventId", cursor))
                    val type = event.optString("type")
                    val chatId = event.optString("chatId")
                    when (type) {
                        "message_created" -> {
                            refreshLists = true
                            if (chatId == selectedChat?.id) {
                                refreshSelectedChat = true
                            } else {
                                val incoming = event.optJSONObject("message")
                                val senderId = incoming?.optString("authorId").orEmpty()
                                val senderLabel = if (senderId == "admin") "Administrator" else "VIP ID: $senderId"
                                val messageId = incoming?.optString("messageId").orEmpty()
                                val isBootstrapCandidate = !bootstrap || messageId == bootstrapMessageId
                                val permissionGranted = Build.VERSION.SDK_INT < 33 ||
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                                if (isBootstrapCandidate && messageId.isNotBlank() && senderId.isNotBlank() &&
                                    senderId != userId && messageId !in notifiedIds && permissionGranted) {
                                    // Commit dedupe before calling NotificationManager: process restart
                                    // between notify() and disk persistence cannot create duplicates.
                                    notifiedIds.add(messageId)
                                    val persisted = JSONArray()
                                    notifiedIds.toList().takeLast(500).forEach { persisted.put(it) }
                                    check(vault.putSync(notifiedKey, persisted.toString())) {
                                        "Notification dedupe state could not be saved."
                                    }
                                    val openChatIntent = Intent(context, MainActivity::class.java).apply {
                                        putExtra(MainActivity.EXTRA_CHAT_ID, chatId)
                                        putExtra(MainActivity.EXTRA_SENDER_VIP_ID, senderId)
                                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    }
                                    val pendingIntent = PendingIntent.getActivity(
                                        context, messageId.hashCode(),
                                        openChatIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                    )
                                    NotificationManagerCompat.from(context).notify(
                                        messageId.hashCode(),
                                        NotificationCompat.Builder(context, "hub_messages")
                                            .setContentIntent(pendingIntent)
                                            .setSmallIcon(android.R.drawable.sym_action_chat)
                                            .setContentTitle("New Chat & Community message")
                                            .setContentText(senderLabel)
                                            .setPriority(NotificationCompat.PRIORITY_HIGH)
                                            .setAutoCancel(true)
                                            .build()
                                    )
                                }
                            }
                        }
                        "moderation_notice" -> {
                            val action = event.optString("action")
                            val reason = event.optString("reason")
                            Toast.makeText(context,
                                if (action == "warn") "Admin warning: $reason" else if (action == "unban") "Admin ne aapka messaging ban remove kiya." else "Admin ne aapki messaging temporarily restrict ki hai: $reason",
                                Toast.LENGTH_LONG).show()
                        }
                        "chat_created", "status_created", "message_delivered", "messages_delivered",
                        "message_read", "chat_read", "message_edited", "message_deleted", "reaction_updated" -> {
                            refreshLists = true
                            if (chatId.isNotBlank() && chatId == selectedChat?.id) refreshSelectedChat = true
                        }
                    }
                }
                if (events.length() > 0) {
                    cursor = maxOf(cursor, result.optLong("cursor", cursor))
                    check(vault.putSync(cursorKey, cursor.toString())) {
                        "Realtime cursor could not be saved."
                    }
                    bootstrap = false
                }
                if (refreshLists) realtimeTick++
                if (refreshSelectedChat) refresh++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the last committed cursor; retry without losing dedupe state.
            }
            kotlinx.coroutines.delay(2500)
        }
    }

    suspend fun loadDirectoryUsers() {
        val data = HubApi.allUsers(baseUrl, token)
        directoryUsers = (0 until data.length()).mapNotNull { index ->
            val row = data.optJSONObject(index) ?: return@mapNotNull null
            HubContact(row.optString("userId"), row.optString("displayName").ifBlank { "User" })
        }.filter { it.id != userId }
    }

    LaunchedEffect(contactId, baseUrl, token) {
        if (contactId.length != 7 || contactId == userId || token.isBlank()) return@LaunchedEffect
        kotlinx.coroutines.delay(250)
        runCatching { HubApi.searchUsers(baseUrl, token, contactId) }
            .onSuccess { results ->
                val match = (0 until results.length()).mapNotNull { results.optJSONObject(it) }
                    .firstOrNull { it.optString("userId") == contactId }
                if (match != null) {
                    contactName = match.optString("displayName").ifBlank { "User" }
                    contactConfirmed = true
                }
            }
    }

    suspend fun loadChats() {
        val data = HubApi.chats(baseUrl, token)
        chats = (0 until data.length()).mapNotNull { index ->
            val item = data.optJSONObject(index) ?: return@mapNotNull null
            val membersJson = item.optJSONArray("memberIds") ?: JSONArray()
            val chatId = item.optString("chatId")
            HubConversation(chatId,
                (0 until membersJson.length()).map { membersJson.optString(it) },
                item.optString("createdAt"), item.optString("chatType", "DIRECT"),
                item.optString("name"), vault.get("hub_chat_icon_" + chatId).orEmpty().ifBlank { item.optString("icon", "👥") },
                item.optBoolean("pinned", false), item.optString("mutedUntil").takeIf { it.isNotBlank() && it != "null" },
                item.optBoolean("locked", false), item.optInt("disappearingSeconds", 0), item.optString("myRole", "Member"), item.optString("description"))
        }
    }

    suspend fun loadChannels() {
        val data = HubApi.channels(baseUrl, token)
        channels = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
    }

    suspend fun loadChannelPosts(channel: JSONObject) {
        val channelId = channel.optString("channelId")
        if (channelId.isBlank()) { channelPosts = emptyList(); return }
        val data = HubApi.channelPosts(baseUrl, token, channelId)
        val posts = data.optJSONArray("posts") ?: JSONArray()
        channelPosts = (0 until posts.length()).mapNotNull { index ->
            val item = posts.optJSONObject(index) ?: return@mapNotNull null
            val author = item.optString("authorId").ifBlank { "Channel member" }
            if (item.optBoolean("mediaAttachment")) {
                HubChannelPost(item.optString("postId"), author, mediaAttachment = true,
                    mimeType = item.optString("mimeType"), originalName = item.optString("originalName"))
            } else {
                val envelope = item.optJSONObject("envelope") ?: return@mapNotNull null
                val text = runCatching { MessageCrypto.decryptText(vault, userId, envelope) }
                    .getOrElse { "[Encrypted channel post could not be opened on this device.]" }
                HubChannelPost(item.optString("postId"), author, text)
            }
        }
        val leadership = HubApi.channelLeadership(baseUrl, token, channelId).optJSONArray("leadership") ?: JSONArray()
        leadershipSummary = (0 until leadership.length()).mapNotNull { index ->
            leadership.optJSONObject(index)?.let { row ->
                val parent = row.optString("parentLeaderName").takeIf { it.isNotBlank() }
                if (row.optString("role") == "MINI_LEADER" && parent != null) "Mini Leader • ${row.optString("displayName")} (under $parent)"
                else "${row.optString("role")} • ${row.optString("displayName")}"
            }
        }
    }

    LaunchedEffect(selectedChannel?.optString("channelId"), channelPosts) {
        val channelId = selectedChannel?.optString("channelId").orEmpty()
        if (channelId.isBlank()) return@LaunchedEffect
        channelPosts.filter { it.mediaAttachment && channelMediaPreviews[it.id].isNullOrBlank() }
            .takeLast(3).forEach { post ->
                runCatching {
                    val encryptedBytes = HubApi.downloadChannelMedia(baseUrl, token, channelId, post.id)
                    require(encryptedBytes.size <= 20 * 1024 * 1024) { "Media is larger than the automatic preview limit." }
                    val envelope = JSONObject(String(encryptedBytes, Charsets.UTF_8))
                    val decoded = withContext(Dispatchers.Default) { MessageCrypto.decryptBytes(vault, userId, envelope) }
                    val extension = post.mimeType.substringAfter("/", "bin").substringBefore(";").take(8)
                    val file = File(context.cacheDir, "hub_channel_${post.id}.$extension")
                    withContext(Dispatchers.IO) { file.writeBytes(decoded) }
                    channelMediaPreviews = channelMediaPreviews + (post.id to file.absolutePath)
                }
            }
    }

    suspend fun loadStatuses() {
        val data = HubApi.statuses(baseUrl, token)
        statuses = (0 until data.length()).mapNotNull { index ->
            val item = data.optJSONObject(index) ?: return@mapNotNull null
            val envelope = item.optJSONObject("envelope") ?: return@mapNotNull null
            val id = item.optString("statusId")
            val owner = item.optString("ownerId")
            val mime = envelope.optString("contentType", "text/plain")
            val mediaMime = mime.lowercase()
            var mediaPath: String? = null
            val captionEnvelope = envelope.optJSONObject("captionEnvelope")
            val text = if (mediaMime.startsWith("image/") || mediaMime.startsWith("video/") || mediaMime.startsWith("audio/")) {
                runCatching {
                    val bytes = MessageCrypto.decryptBytes(vault, userId, envelope)
                    val extension = when {
                        mediaMime.contains("png") -> "png"
                        mediaMime.contains("webp") -> "webp"
                        mediaMime.contains("gif") -> "gif"
                        mediaMime.contains("mp4") -> "mp4"
                        mediaMime.contains("webm") -> "webm"
                        mediaMime.contains("mpeg") -> "mp3"
                        mediaMime.contains("wav") -> "wav"
                        else -> if (mediaMime.startsWith("image/")) "jpg" else if (mediaMime.startsWith("video/")) "mp4" else "audio"
                    }
                    val file = File(context.cacheDir, "hub_status_$id.$extension")
                    file.writeBytes(bytes)
                    mediaPath = file.absolutePath
                    captionEnvelope?.let { MessageCrypto.decryptText(vault, userId, it) }.orEmpty()
                }.getOrElse { "[Encrypted media status could not be opened on this device.]" }
            } else {
                runCatching { MessageCrypto.decryptText(vault, userId, envelope) }
                    .getOrDefault("[Encrypted status could not be opened on this device.]")
            }
            val createdAt = item.optString("createdAt")
            val timestamp = parseHubTimestampMillis(createdAt)
            vault.put("hub_status_envelope_$id", envelope.toString())
            ChatHistoryStore.upsert(vault, userId, "hub_status_$id", "hub_status",
                "Status by $owner\n$text", timestamp)
            HubUiStatus(id, owner, text, createdAt, mediaPath, mediaMime, envelope.optString("originalName"), item.optBoolean("viewedByMe", false), item.optInt("viewCount", 0))
        }
    }

    suspend fun loadMessages(chat: HubConversation) {
        withContext(Dispatchers.Main.immediate) { messageLoadStatus = "Loading messages • chatId: ${chat.id}" }
        val decryptFailures = java.util.concurrent.atomic.AtomicInteger(0)
        val requestSequence = messageLoadSequence
            .computeIfAbsent(chat.id) { java.util.concurrent.atomic.AtomicLong(0L) }
            .incrementAndGet()
        val cacheKey = "hub_chat_decrypted_cache_${userId}_${chat.id}"
        val cachedMessages = runCatching {
            val cached = JSONArray(vault.get(cacheKey) ?: "[]")
            (0 until cached.length()).mapNotNull { i ->
                val row = cached.optJSONObject(i) ?: return@mapNotNull null
                val id = row.optString("id")
                if (id.isBlank()) return@mapNotNull null
                HubUiMessage(id, row.optString("authorId"), row.optString("text"), row.optString("createdAt"),
                    row.optString("fileId").takeIf { it.isNotBlank() }, row.optString("fileName").takeIf { it.isNotBlank() },
                    row.optBoolean("starred"), row.optInt("readCount"), row.optInt("recipientCount"), row.optBoolean("unread"),
                    row.optString("deliveryStatus", "Sent"), row.optString("deliveryError"), row.optString("mimeType"))
            }
        }.getOrDefault(emptyList())
        val locallyQueuedMessages = loadHubPending(vault, userId, chat.id).map { row ->
            HubUiMessage(row.id, userId, row.text, row.createdAt, deliveryStatus = row.status, deliveryError = row.error)
        }
        val localFirstMessages = (cachedMessages + locallyQueuedMessages)
            .distinctBy { it.id }
            .sortedBy { parseHubTimestampMillis(it.createdAt) }
        if (localFirstMessages.isNotEmpty()) withContext(Dispatchers.Main.immediate) {
            if (messageLoadSequence[chat.id]?.get() == requestSequence && selectedChat?.id == chat.id) {
                messages = localFirstMessages
                messageLoadStatus = "Local cache: ${cachedMessages.size} • queued: ${locallyQueuedMessages.size} • syncing…"
            }
        }
        // Legacy duplicates are merged server-side; read all remaining same-pair threads
        // concurrently as a compatibility fallback for older server data.
        val relatedChats = if (chat.type == "DIRECT") {
            chats.filter { it.type == "DIRECT" && it.members.toSet() == chat.members.toSet() }
        } else listOf(chat)
        val sourceChats = (relatedChats.ifEmpty { listOf(chat) }).distinctBy { it.id }
        val pageResults = coroutineScope {
            sourceChats.map { sourceChat ->
                async(Dispatchers.IO) {
                    sourceChat to runCatching { HubApi.messagesWithRetry(baseUrl, token, sourceChat.id) }
                }
            }.awaitAll()
        }
        val successfulPages = pageResults.mapNotNull { (sourceChat, result) ->
            result.getOrNull()?.let { sourceChat to it }
        }
        if (successfulPages.isEmpty()) {
            val failures = pageResults.mapNotNull { (sourceChat, result) ->
                result.exceptionOrNull()?.let { "${sourceChat.id}: ${it.message ?: it.javaClass.simpleName}" }
            }
            throw IllegalStateException("Could not refresh any related chat. Local messages remain available. ${failures.joinToString(" | ")}")
        }
        val data = JSONArray()
        successfulPages.forEach { (_, page) ->
            for (i in 0 until page.length()) page.optJSONObject(i)?.let { data.put(it) }
        }
        // Worker GET batches delivery receipts in D1; avoid one HTTP request per incoming row.
        coroutineScope {
            sourceChats.map { sourceChat ->
                async(Dispatchers.IO) { runCatching { HubApi.markChatRead(baseUrl, token, sourceChat.id) } }
            }.awaitAll()
        }
        val stillCurrentAfterFetch = withContext(Dispatchers.Main.immediate) {
            messageLoadSequence[chat.id]?.get() == requestSequence && selectedChat?.id == chat.id
        }
        if (!stillCurrentAfterFetch) return
        val indexKey = "hub_chat_message_index_${userId}_${chat.id}"
        val savedIds = runCatching { JSONArray(vault.get(indexKey) ?: "[]") }.getOrElse { JSONArray() }
        val knownIds = mutableSetOf<String>().apply { for (i in 0 until savedIds.length()) add(savedIds.optString(i)) }
        val rawRows = (0 until data.length()).mapNotNull { index ->
            data.optJSONObject(index)?.takeIf { item ->
                item.optString("messageId").isNotBlank() &&
                    (item.isNull("deletedAt") || item.optString("deletedAt").isBlank())
            }
        }
        val decryptedRows = coroutineScope {
            rawRows.map { item ->
                async(Dispatchers.Default) {
                    val id = item.optString("messageId")
                    val envelope = item.optJSONObject("envelope")
                    val author = item.optString("authorId")
                    val createdAt = item.optString("createdAt")
                    val text = if (envelope == null) {
                        "[Message unavailable: encrypted envelope missing from server response. Ask the sender to resend this message.]"
                    } else {
                        runCatching { MessageCrypto.decryptText(vault, userId, envelope) }
                            .getOrElse {
                                decryptFailures.incrementAndGet()
                                "[Encrypted message could not be opened: ${it.javaClass.simpleName}: ${it.message ?: "key/decrypt error"}]"
                            }
                    }
                    val file = parseAttachmentText(text)
                    val displayText = file?.optString("displayText") ?: text
                    val readCount = item.optInt("readCount", 0)
                    val message = HubUiMessage(id, author, displayText, createdAt,
                        file?.optString("fileId")?.takeIf { it.isNotBlank() },
                        file?.optString("fileName")?.takeIf { it.isNotBlank() },
                        item.optBoolean("starred", false), readCount, item.optInt("recipientCount", 0),
                        author != userId && item.isNull("myReadAt"),
                        when {
                            author != userId -> "Received"
                            item.optInt("recipientCount", 0) > 0 && readCount >= item.optInt("recipientCount", 0) -> "Read"
                            item.optInt("recipientCount", 0) > 0 && item.optInt("deliveredCount", 0) >= item.optInt("recipientCount", 0) -> "Delivered"
                            else -> "Sent"
                        }, mimeType = file?.optString("mimeType").orEmpty())
                    item to message
                }
            }.awaitAll()
        }
        val loaded = decryptedRows.map { (item, message) ->
            val id = message.id
            val timestamp = parseHubTimestampMillis(message.createdAt)
            item.optJSONObject("envelope")?.let { vault.put("hub_message_envelope_$id", it.toString()) }
            val historySender = if (message.authorId == "admin") "Administrator" else "VIP ID: ${message.authorId}"
            ChatHistoryStore.upsert(vault, userId, "hub_$id", "hub_message",
                "Chat ${chat.id} • Sender $historySender\n${message.text}", timestamp)
            knownIds.add(id)
            message
        }
        vault.put(indexKey, JSONArray(knownIds.toList()).toString())
        val pending = loadHubPending(vault, userId, chat.id).map { row ->
            HubUiMessage(row.id, userId, row.text, row.createdAt, deliveryStatus = row.status, deliveryError = row.error)
        }
        val currentMessages = withContext(Dispatchers.Main.immediate) {
            if (messageLoadSequence[chat.id]?.get() == requestSequence && selectedChat?.id == chat.id) messages
            else null
        } ?: return
        val mergedById = linkedMapOf<String, HubUiMessage>()
        (pending + currentMessages + loaded).forEach { mergedById[it.id] = it }
        withContext(Dispatchers.Main.immediate) {
            if (messageLoadSequence[chat.id]?.get() == requestSequence && selectedChat?.id == chat.id) {
                messages = mergedById.values.sortedBy { parseHubTimestampMillis(it.createdAt) }
                decryptErrors = decryptFailures.get()
                messageLoadStatus = "API messages: ${data.length()} • visible: ${messages.size} • decrypt errors: ${decryptErrors} • chatId: ${chat.id}"
                val cacheRows = JSONArray()
                messages.forEach { row ->
                    cacheRows.put(JSONObject().put("id", row.id).put("authorId", row.authorId).put("text", row.text)
                        .put("createdAt", row.createdAt).put("fileId", row.fileId ?: "").put("fileName", row.fileName ?: "")
                        .put("starred", row.starred).put("readCount", row.readCount).put("recipientCount", row.recipientCount)
                        .put("unread", row.unread).put("deliveryStatus", row.deliveryStatus).put("deliveryError", row.deliveryError)
                        .put("mimeType", row.mimeType))
                }
                vault.put(cacheKey, cacheRows.toString())
            }
        }
    }
    LaunchedEffect(selectedChat?.id, messages, baseUrl, token) {
        val chat = selectedChat ?: return@LaunchedEffect
        if (baseUrl.isBlank() || token.isBlank()) return@LaunchedEffect
        messages.filter { row ->
            !row.fileId.isNullOrBlank() &&
                (row.mimeType.startsWith("image/") || row.mimeType.startsWith("video/")) &&
                attachmentPreviews[row.id].isNullOrBlank()
        }.takeLast(3).forEach { row ->
            runCatching {
                val encryptedBytes = HubApi.downloadFile(baseUrl, token, row.fileId!!)
                require(encryptedBytes.size <= 20 * 1024 * 1024) { "Media is larger than the automatic preview limit." }
                val envelope = JSONObject(String(encryptedBytes, Charsets.UTF_8))
                val decoded = withContext(Dispatchers.Default) { MessageCrypto.decryptBytes(vault, userId, envelope) }
                val extension = row.mimeType.substringAfter("/", "bin").substringBefore(";").take(8)
                val preview = File(context.cacheDir, "hub_preview_${row.id}.$extension")
                withContext(Dispatchers.IO) { preview.writeBytes(decoded) }
                attachmentPreviews = attachmentPreviews + (row.id to preview.absolutePath)
            }
        }
    }

    suspend fun getRecipientKeys(
        recipientIds: List<String>,
        enforceVerifiedContacts: Boolean = true
    ): Map<String, String> {
        val unique = (recipientIds + userId).distinct()
        val remoteIds = unique.filter { it != userId }
        val output = linkedMapOf<String, String>()
        output[userId] = MessageCrypto.publicKey(vault, userId)
        if (remoteIds.isNotEmpty()) output.putAll(HubApi.publicKeys(baseUrl, token, remoteIds))
        if (userId != "admin") {
            val adminKey = HubApi.request(baseUrl, token, "GET", "/v1/admin/chat-key").optString("publicKey")
            require(adminKey.isNotBlank()) { "Admin chat-access key register nahi hui. Admin ko pehle Control Center open karna hoga." }
            output["admin"] = adminKey
        }
        val missing = unique.filter { it !in output }
        require(missing.isEmpty()) { "Public encryption key missing for: ${missing.joinToString()}" }
        // Trust-on-first-use: use the latest public key fetched from the authenticated HTTPS API.
        // Record key changes for optional security information, but do not block message sending.
        remoteIds.forEach { id ->
            val fingerprint = MessageCrypto.fingerprint(output.getValue(id))
            val keyName = "hub_verified_fingerprint_${id}"
            val previous = vault.get(keyName)
            if (!previous.isNullOrBlank() && previous != fingerprint) {
                vault.put("hub_key_change_notice_${id}", fingerprint)
                Toast.makeText(context, "Contact $id ki encryption key change hui. Latest server key use ki ja rahi hai; agar change unexpected hai to identity verify karein.", Toast.LENGTH_LONG).show()
            }
            vault.put(keyName, fingerprint)
        }
        return output
    }

    suspend fun captureHubLoadFailure(label: String, action: suspend () -> Unit): String? {
        return try {
            action()
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            "$label: ${failure.message ?: failure.javaClass.simpleName}"
        }
    }

    LaunchedEffect(baseUrl, token) {
        if (baseUrl.isBlank() || token.isBlank()) return@LaunchedEffect
        runCatching { HubApi.publicUiConfig(baseUrl, token) }
            .onSuccess { uiConfig = it }
        try {
            // Only /health decides whether the HTTPS backend itself is reachable.
            // Optional contacts/directory/channels/status failures must not flip this to disconnected.
            HubApi.health(baseUrl)
            serverConnected = true
            error = ""
            val failures = coroutineScope {
                awaitAll(
                    async {
                        captureHubLoadFailure("Encryption setup") {
                            withContext(Dispatchers.Default) { MessageCrypto.ensureKeyPair(vault, userId) }
                        }
                    },
                    async {
                        captureHubLoadFailure("Contacts") {
                            val remoteContacts = HubApi.contacts(baseUrl, token)
                            val serverRows = (0 until remoteContacts.length()).mapNotNull { i ->
                                remoteContacts.optJSONObject(i)?.let { HubContact(it.optString("userId"), it.optString("displayName")) }
                            }
                            contacts = (contacts + serverRows).filter { it.id.isNotBlank() && it.name.isNotBlank() }.distinctBy { it.id }
                            saveHubContacts(vault, userId, contacts)
                            val contactsToSync = contacts
                            HubBackgroundScope.scope.launch {
                                contactsToSync.chunked(4).forEach { batch ->
                                    batch.map { contact ->
                                        async { runCatching { HubApi.saveContact(baseUrl, token, contact.id, contact.name) } }
                                    }.awaitAll()
                                }
                            }
                        }
                    },
                    async { captureHubLoadFailure("Chats") { loadChats() } },
                    async { captureHubLoadFailure("Directory") { loadDirectoryUsers() } },
                    async { captureHubLoadFailure("Channels") { loadChannels() } },
                    async { captureHubLoadFailure("Statuses") { loadStatuses() } }
                )
            }.filterNotNull()
            if (failures.isNotEmpty()) {
                error = "Backend connected; partial sync issue: ${failures.joinToString(" | ")}"
                messageLoadStatus = "BACKEND CONNECTED • PARTIAL SYNC • ${failures.joinToString(" • ").take(180)}"
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            serverConnected = false
            error = "Backend health check failed: ${failure.message ?: failure.javaClass.simpleName}"
        }
    }

    LaunchedEffect(baseUrl, token) {
        if (baseUrl.isBlank() || token.isBlank()) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(30_000)
            try {
                HubApi.health(baseUrl)
                serverConnected = true
                runCatching { uiConfig = HubApi.publicUiConfig(baseUrl, token) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                serverConnected = false
            }
        }
    }

    LaunchedEffect(realtimeTick) {
        if (realtimeTick > 0 && baseUrl.isNotBlank() && token.isNotBlank()) {
            try {
                loadChats()
                loadStatuses()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The next realtime tick retries this refresh.
            }
        }
    }

    LaunchedEffect(initialChatId, initialSenderVipId, chats, serverConnected) {
        if (!serverConnected) return@LaunchedEffect
        val requestedChatId = initialChatId?.takeIf { it.isNotBlank() }
        val senderVipId = initialSenderVipId?.takeIf { it.isNotBlank() }
        if (requestedChatId == null && senderVipId == null) return@LaunchedEffect
        val targetChat = requestedChatId?.let { id -> chats.firstOrNull { it.id == id } }
            ?: senderVipId?.let { sender -> chats.firstOrNull { it.type == "DIRECT" && sender in it.members } }
        if (targetChat == null) {
            error = "Notification wali chat is account ki chat list mein nahi mili. Chat list refresh karein ya sender se naya message mangwayein."
            onNotificationChatOpened()
            return@LaunchedEffect
        }
        selectedChat = targetChat
        onNotificationChatOpened()
    }

    LaunchedEffect(selectedChat?.id, refresh, baseUrl, token) {
        val chat = selectedChat ?: return@LaunchedEffect
        if (baseUrl.isNotBlank() && token.isNotBlank()) {
            // Keep the current/local conversation visible while the remote refresh runs.
            // loadMessages restores the encrypted cache and pending outbox before network I/O.
            decryptErrors = 0
            messageLoadStatus = "Loading messages • chatId: ${chat.id}"
            // Detach message loading from the composition coroutine. A state change or
            // navigation cannot cancel the in-flight authenticated fetch.
            HubBackgroundScope.scope.launch {
                try {
                    loadMessages(chat)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    withContext(Dispatchers.Main.immediate) {
                        if (selectedChat?.id == chat.id) {
                            val detail = failure.message ?: failure.javaClass.simpleName
                            error = detail
                            messageLoadStatus = "MESSAGE LOAD ERROR • ${failure.javaClass.simpleName}: $detail • chatId: ${chat.id}"
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(selectedChat?.id) {
        replyTarget = null
        // Message list is cleared by the fetch effect before its background request starts.
        val chat = selectedChat ?: return@LaunchedEffect
        unlockedChatId = if (vault.has("hub_chat_lock_pin_" + chat.id)) "" else chat.id
        chatUnlockInput = ""
        showAdvancedFeatures = false
    }

    LaunchedEffect(selectedChat?.id, messageText) {
        val chat = selectedChat ?: return@LaunchedEffect
        kotlinx.coroutines.delay(500)
        while (true) {
            runCatching { HubApi.updatePresence(baseUrl, token, chat.id, messageText.isNotBlank()) }
            runCatching {
                val presence = HubApi.chatPresence(baseUrl, token, chat.id)
                val online = presence.optJSONArray("onlineUserIds") ?: JSONArray()
                val typing = presence.optJSONArray("typingUserIds") ?: JSONArray()
                onlineUserIds = (0 until online.length()).map { online.optString(it) }
                typingUserIds = (0 until typing.length()).map { typing.optString(it) }
            }
            kotlinx.coroutines.delay(if (messageText.isNotBlank()) 2500 else 30000)
        }
    }

    LaunchedEffect(selectedChat?.id, baseUrl, token) {
        val vipId = selectedChat?.members?.firstOrNull { it != userId } ?: return@LaunchedEffect
        if (vipId.length != 7 || token.isBlank()) return@LaunchedEffect
        // Directory lookup runs in the process-lifetime scope, not the composition scope.
        HubBackgroundScope.scope.launch {
            try {
                val rows = HubApi.searchUsers(baseUrl, token, vipId)
                val match = (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
                    .firstOrNull { it.optString("userId") == vipId }
                val name = match?.optString("displayName").orEmpty().trim()
                if (name.isNotBlank()) {
                    withContext(Dispatchers.Main.immediate) {
                        val resolved = HubContact(vipId, name)
                        directoryUsers = (directoryUsers.filterNot { it.id == vipId } + resolved)
                        contacts = (contacts.filterNot { it.id == vipId } + resolved)
                        saveHubContacts(vault, userId, contacts)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // Keep the cached contact name; transient directory failures must not break chat.
            }
        }
    }

    LaunchedEffect(hubMessageListState, selectedChat?.id) {
        snapshotFlow {
            val layout = hubMessageListState.layoutInfo
            layout.totalItemsCount == 0 ||
                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) >= layout.totalItemsCount - 1
        }.collect { isNearLatestMessage = it }
    }

    LaunchedEffect(messages.lastOrNull()?.id, messages.size, selectedChat?.id) {
        if (messages.isNotEmpty()) {
            // Opening a chat and every send/receive update must land on the newest row.
            hubMessageListState.animateScrollToItem(messages.lastIndex)
            forceScrollToLatest = false
        }
    }

    LaunchedEffect(selectedChat?.id, baseUrl, token) {
        val chat = selectedChat ?: return@LaunchedEffect
        if (baseUrl.isNotBlank() && token.isNotBlank()) {
            contactFingerprints = runCatching {
                HubApi.publicKeys(baseUrl, token, chat.members.filter { it != userId })
                    .mapValues { (_, key) -> MessageCrypto.fingerprint(key) }
            }.getOrElse {
                error = it.message ?: "Contact fingerprint load nahi hua."
                emptyMap()
            }
        } else contactFingerprints = emptyMap()
    }

    fun runAction(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        HubBackgroundScope.scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                withContext(Dispatchers.Main.immediate) { error = e.message ?: "Hub request failed." }
            } finally {
                withContext(Dispatchers.Main.immediate) { busy = false }
            }
        }
    }

    fun queueGroupAction(kind: String, chatId: String, payload: JSONObject) {
        val action = HubPendingAction(
            id = java.util.UUID.randomUUID().toString(),
            chatId = chatId,
            kind = kind,
            payload = payload.toString(),
            createdAt = java.time.Instant.now().toString()
        )
        runAction {
            withContext(Dispatchers.IO) {
                saveHubPendingActions(vault, userId, loadHubPendingActions(vault, userId) + action)
            }
            try {
                executeHubPendingAction(baseUrl, token, action)
                withContext(Dispatchers.IO) { removeHubPendingAction(vault, userId, action.id) }
                loadChats()
                if (action.kind.startsWith("CHANNEL_")) {
                    loadChannels()
                    selectedChannel?.let { loadChannelPosts(it) }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.IO) {
                    updateHubPendingActionError(vault, userId, action.id, e.message ?: "Waiting for connection/server confirmation.")
                }
                throw e
            }
        }
    }

    fun applyMessageTone(tone: String) {
        val draft = messageText.trim()
        if (draft.isBlank()) { error = "Pehle message likhein."; return }
        val apiKey = vault.get("agent_key").orEmpty()
        if (apiKey.isBlank() && token.isBlank()) { error = "AI Tone Fixer ke liye Admin AI provider ya local API key configure karein."; return }
        runAction {
            val polished = GeminiClient.ask(
                apiKey,
                vault.get("agent_model") ?: "gemini-3.5-flash-lite",
                "Rewrite this message in a $tone tone. Preserve the original meaning, do not add facts, and return only the rewritten message:\\n$draft",
                responseLanguage = LanguagePreferencePolicy.effectiveLanguage(vault),
                backupModels = listOf("agent_backup_model_1", "agent_backup_model_2", "agent_backup_model_3")
                    .mapNotNull { vault.get(it)?.takeIf(String::isNotBlank) },
                gatewayBaseUrl = baseUrl,
                gatewayToken = token
            )
            withContext(Dispatchers.Main.immediate) { messageText = polished.trim() }
        }
    }

    // Persist before network I/O; failed optimistic messages remain visible and recoverable.
    val sendChatMessage: () -> Unit = send@{
        val chat = selectedChat
        val outgoingText = messageText.trim()
        if (chat == null) { error = "Pehle conversation open karein."; return@send }
        if (outgoingText.isBlank() || busy) return@send
        if (chat.id.isBlank() || chat.members.none { it != userId }) {
            error = "Selected conversation ya recipient VIP ID valid nahi hai."; return@send
        }
        val riskSignals = LinkRiskDetector.signalCount(outgoingText)
        if (riskSignals > 0 && linkGuardConfirmedText != outgoingText) {
            linkGuardPendingText = outgoingText
            return@send
        }
        val reply = replyTarget
        val messagePayload = if (reply != null) "[Reply to ${reply.authorId}: ${reply.text.take(120)}]\\n$outgoingText" else outgoingText
        linkGuardConfirmedText = null
        val temporaryId = java.util.UUID.randomUUID().toString()
        val createdAt = java.time.Instant.now().toString()
        val pendingRow = HubPendingMessage(temporaryId, messagePayload, createdAt, "Pending")
        runAction {
            withContext(Dispatchers.IO) {
                saveHubPending(vault, userId, chat.id, loadHubPending(vault, userId, chat.id) + pendingRow)
            }
            withContext(Dispatchers.Main.immediate) {
                forceScrollToLatest = true
                messages = (messages + HubUiMessage(temporaryId, userId, messagePayload, createdAt, deliveryStatus = "Pending")).distinctBy { it.id }
                messageText = ""
                replyTarget = null
            }
            try {
                if (riskSignals > 0) {
                    val risk = HubApi.reportLinkRisk(baseUrl, token, if (riskSignals >= 3) "HIGH" else "SUSPICIOUS", riskSignals)
                    if (risk.optBoolean("autoBlocked")) throw IllegalStateException("Repeated suspicious-link signals ke baad account messaging 24 hours ke liye auto-block ho gayi.")
                }
                val keys = getRecipientKeys(chat.members)
                val envelope = withContext(Dispatchers.Default) { MessageCrypto.encryptText(messagePayload, keys) }
                val response = HubApi.sendMessage(baseUrl, token, chat.id, envelope, "text", temporaryId)
                val serverMessage = response.optJSONObject("message") ?: response
                val serverId = serverMessage.optString("messageId").ifBlank { temporaryId }
                val sentAt = serverMessage.optString("createdAt").ifBlank { createdAt }
                saveHubPending(vault, userId, chat.id, loadHubPending(vault, userId, chat.id).map {
                    if (it.id == temporaryId) it.copy(status = "Sent", error = "") else it
                })
                messages = messages.map { row ->
                    if (row.id == temporaryId) row.copy(createdAt = sentAt, deliveryStatus = "Sent", deliveryError = "") else row
                }
                if (serverId.isNotBlank()) {
                    val idx = "hub_chat_message_index_${userId}_${chat.id}"
                    val ids = runCatching { JSONArray(vault.get(idx) ?: "[]") }.getOrElse { JSONArray() }
                    if ((0 until ids.length()).none { ids.optString(it) == serverId }) ids.put(serverId)
                    vault.put(idx, ids.toString())
                }
                ChatHistoryStore.upsert(vault, userId, "hub_${serverId.ifBlank { temporaryId }}", "hub_message",
                    "Chat ${chat.id} • Sender $userId\n$messagePayload",
                    parseHubTimestampMillis(sentAt))
                runCatching { loadMessages(chat) }.onFailure { error = "Message server par save ho gaya; refresh issue: ${it.message}" }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                val exact = e.message ?: e.javaClass.simpleName
                val pending = isHubTransientFailure(e)
                val current = loadHubPending(vault, userId, chat.id)
                saveHubPending(vault, userId, chat.id, current.map {
                    if (it.id == temporaryId) it.copy(status = if (pending) "Pending" else "Failed", error = exact) else it
                })
                messages = messages.map {
                    if (it.id == temporaryId) it.copy(deliveryStatus = if (pending) "Pending" else "Failed", deliveryError = exact) else it
                }
                error = if (pending) "Server confirmation pending: $exact" else exact
            }
        }
    }

    LaunchedEffect(selectedChat?.id, baseUrl, token) {
        while (true) {
            kotlinx.coroutines.delay(12000)
            val chat = selectedChat ?: continue
            if (!busy && baseUrl.isNotBlank() && token.isNotBlank()) {
                val retryable = loadHubPending(vault, userId, chat.id).filter { it.status == "Pending" }
                for (row in retryable) {
                    // Detach each retry from LaunchedEffect so navigating away cannot cancel the request.
                    HubBackgroundScope.scope.launch {
                        try {
                            val keys = getRecipientKeys(chat.members)
                            val envelope = withContext(Dispatchers.Default) { MessageCrypto.encryptText(row.text, keys) }
                            HubApi.sendMessage(baseUrl, token, chat.id, envelope, "text", row.id)
                            saveHubPending(vault, userId, chat.id, loadHubPending(vault, userId, chat.id).map {
                                if (it.id == row.id) it.copy(status = "Sent", error = "") else it
                            })
                            messages = messages.map { if (it.id == row.id) it.copy(deliveryStatus = "Sent", deliveryError = "") else it }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            val exact = failure.message ?: failure.javaClass.simpleName
                            val pending = isHubTransientFailure(failure)
                            saveHubPending(vault, userId, chat.id, loadHubPending(vault, userId, chat.id).map {
                                if (it.id == row.id) it.copy(status = if (pending) "Pending" else "Failed", error = exact) else it
                            })
                            messages = messages.map {
                                if (it.id == row.id) it.copy(deliveryStatus = if (pending) "Pending" else "Failed", deliveryError = exact) else it
                            }
                            error = if (pending) "Server confirmation pending: $exact" else exact
                        }
                    }
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && selectedChat != null) {
            runAction {
                val chat = selectedChat!!
                val originalBytes = withContext(Dispatchers.IO) { readBoundedAttachment(context, uri, 25 * 1024 * 1024) }
                val originalName = displayFileName(context, uri)
                val originalMime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val bytes = if (originalMime.startsWith("image/", true)) withContext(Dispatchers.Default) { compressHubImage(context, uri) } else originalBytes
                val mime = if (originalMime.startsWith("image/", true)) "image/jpeg" else originalMime
                val fileName = if (mime == "image/jpeg" && !originalName.endsWith(".jpg", true) && !originalName.endsWith(".jpeg", true))
                    originalName.substringBeforeLast('.', originalName) + ".jpg" else originalName
                require(featureFlags.optBoolean("files_attachments", true)) { "Admin ne Files / Attachments feature OFF ki hui hai." }
                if (mime.startsWith("video/", true)) require(featureFlags.optBoolean("videos_send", true)) { "Admin ne Videos Send OFF kiya hua hai." }
                if (mime.startsWith("audio/", true)) require(featureFlags.optBoolean("audio_voice_send", true)) { "Admin ne Audio / Voice Send OFF kiya hua hai." }
                val keys = getRecipientKeys(chat.members)
                val encryptedEnvelope = withContext(Dispatchers.Default) { MessageCrypto.encryptBytes(bytes, keys) }
                    .put("contentType", mime)
                    .put("originalName", fileName)
                val localBackupDirectory = File(context.filesDir, "hub-backup").apply { mkdirs() }
                val localBackupName = "sent_${System.currentTimeMillis()}_${fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")}.spenc"
                withContext(Dispatchers.IO) { File(localBackupDirectory, localBackupName).writeBytes(encryptedEnvelope.toString().toByteArray(Charsets.UTF_8)) }
                uploadingFileName = fileName
                uploadProgress = 0f
                val stored = try {
                    HubApi.uploadFile(baseUrl, token, chat.id, fileName,
                        encryptedEnvelope.toString().toByteArray(Charsets.UTF_8), mime, originalBytes.size.toLong()) { sent, total ->
                        uploadProgress = if (total > 0L) sent.toFloat() / total.toFloat() else 0f
                    }
                } finally {
                    uploadingFileName = ""
                    uploadProgress = 0f
                }
                val payload = JSONObject()
                    .put("fileId", stored.getString("fileId"))
                    .put("fileName", fileName)
                    .put("mimeType", mime)
                    .put("displayText", "Attachment: $fileName")
                val messageEnvelope = withContext(Dispatchers.Default) { MessageCrypto.encryptText("@@SHAHZAD_FILE@@" + payload.toString(), keys) }
                val attachmentMessageType = when {
                    mime.startsWith("video/", true) -> "video"
                    mime.startsWith("audio/", true) -> "audio"
                    else -> "file"
                }
                val sentMessage = HubApi.sendMessage(baseUrl, token, chat.id, messageEnvelope, attachmentMessageType)
                val sentRow = sentMessage.optJSONObject("message") ?: sentMessage
                val sentMessageId = sentRow.optString("messageId")
                if ((mime.startsWith("image/") || mime.startsWith("video/")) && sentMessageId.isNotBlank()) {
                    val extension = mime.substringAfter("/", "bin").substringBefore(";").take(8)
                    val localPreview = File(context.cacheDir, "hub_preview_$sentMessageId.$extension")
                    withContext(Dispatchers.IO) { localPreview.writeBytes(bytes) }
                    attachmentPreviews = attachmentPreviews + (sentMessageId to localPreview.absolutePath)
                }
                ChatHistoryStore.append(vault, "hub_file", fileName, userId)
                loadMessages(chat)
                refresh++
            }
        }
    }

    val validThemePresets = setOf("royal_emerald", "midnight_blue", "champagne", "light_pearl")
    val preset = userThemeOverride.takeIf { it in validThemePresets }
        ?: uiConfig.optString("preset", "royal_emerald").takeIf { it in validThemePresets }
        ?: "royal_emerald"
    fun applyUserThemeOverride(value: String) {
        userThemeOverride = value
        if (value.isBlank()) vault.remove("hub_theme_override_$userId")
        else vault.put("hub_theme_override_$userId", value)
    }
    val bubbleRadiusDp = uiConfig.optDouble("bubbleRadius", 16.0).toFloat().coerceIn(10f, 28f).dp
    val messageSpacingDp = uiConfig.optDouble("messageSpacing", 5.0).toFloat().coerceIn(2f, 16f).dp
    val iconVerticalOffsetDp = uiConfig.optDouble("iconVerticalOffset", 0.0).toFloat().coerceIn(-12f, 12f).dp
    val backgroundTop = when (preset) {
        "midnight_blue" -> Color(0xFF071426)
        "champagne" -> Color(0xFF211A13)
        "light_pearl" -> Color(0xFFEAF1F0)
        else -> AdvanceChatTheme.BackgroundTop
    }
    val backgroundBottom = when (preset) {
        "midnight_blue" -> Color(0xFF101F38)
        "champagne" -> Color(0xFF38291B)
        "light_pearl" -> Color(0xFFF8FBFA)
        else -> AdvanceChatTheme.BackgroundBottom
    }
    val outgoingBubble = when (preset) {
        "midnight_blue" -> Color(0xFF183B66)
        "champagne" -> Color(0xFF594126)
        "light_pearl" -> Color(0xFFB7D8CE)
        else -> Color(0xFF2C4E24)
    }
    val messageTextColor = if (preset == "light_pearl") Color(0xFF14221D) else Color.White
    val incomingBubble = when (preset) {
        "midnight_blue" -> Color(0xFF162B49)
        "champagne" -> Color(0xFF352B22)
        "light_pearl" -> Color(0xFFFFFFFF)
        else -> Color(0xFF163325)
    }
    CompositionLocalProvider(LocalContentColor provides AdvanceChatTheme.White) {
    Column(Modifier.fillMaxSize().imePadding().background(
        Brush.verticalGradient(listOf(backgroundTop, backgroundBottom))
    )) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedChat != null) {
                val headerVip = selectedChat!!.members.firstOrNull { it != userId }
                val headerName = headerVip?.let { vip ->
                    contacts.firstOrNull { it.id == vip }?.name
                        ?: directoryUsers.firstOrNull { it.id == vip }?.name
                }?.takeIf { it.isNotBlank() }
                val headerDisplayName = headerName
                    ?: selectedChat!!.name.takeIf { selectedChat!!.type == "DIRECT" && it.isNotBlank() }
                val headerAvatarLetter = headerDisplayName?.trim()?.firstOrNull()
                    ?: headerVip?.trim()?.firstOrNull()
                    ?: 'A'
                TextButton(onClick = { selectedChat = null; showAdvancedFeatures = false; messageText = "" },
                    contentPadding = PaddingValues(horizontal = 5.dp)) {
                    Text("←", color = AdvanceChatTheme.Gold, fontSize = 25.sp)
                }
                Surface(modifier = Modifier.size(40.dp), shape = RoundedCornerShape(50),
                    color = Color(0xFF132620), border = BorderStroke(1.5.dp, AdvanceChatTheme.Gold)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(headerAvatarLetter.toString().uppercase(), color = AdvanceChatTheme.GoldHighlight, fontSize = 17.sp, fontWeight = FontWeight.Black)
                    }
                }
                Column(Modifier.weight(1f).padding(start = 9.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    val chatHeaderTitle = if (selectedChat!!.type == "DIRECT") {
                        headerDisplayName ?: headerVip?.takeIf { it.isNotBlank() } ?: "VIP Contact"
                    } else {
                        selectedChat!!.name.ifBlank { headerName ?: "Group Chat" }
                    }
                    Text(chatHeaderTitle,
                        color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    val headerVipId = headerVip.orEmpty()
                    if (selectedChat!!.type == "GROUP") {
                        Text("Role: ${selectedChat!!.role}", color = AdvanceChatTheme.GoldHighlight, fontSize = 10.sp)
                    } else {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("VIP ID: $headerVipId", color = AdvanceChatTheme.GoldHighlight, fontSize = 10.sp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    when {
                                        headerVipId in typingUserIds -> "Typing…"
                                        headerVipId in onlineUserIds -> "Online"
                                        serverConnected -> "Offline"
                                        else -> "Connecting..."
                                    },
                                    color = if (headerVipId in onlineUserIds || headerVipId in typingUserIds) Color(0xFF62DDA7) else AdvanceChatTheme.SecondaryText,
                                    fontSize = 9.sp
                                )
                            }
                            // The header identifies the other participant only. The signed-in
                            // user's own VIP ID remains available in account/profile settings.
                        }
                    }
                    if (selectedChat?.id == secretRoomChatId && secretRoomExpiresAt.isNotBlank()) {
                        val seconds = redRoomRemainingMs / 1000L
                        val timeLabel = if (seconds >= 3600) "%02d:%02d:%02d".format(seconds / 3600, (seconds % 3600) / 60, seconds % 60)
                            else "%02d:%02d".format(seconds / 60, seconds % 60)
                        Text("Red Room expires in $timeLabel", color = if (redRoomRemainingMs < 60_000L) Color(0xFFFF7A70) else AdvanceChatTheme.GoldHighlight, fontSize = 10.sp)
                    }
                }
                IconButton(onClick = { Toast.makeText(context, "Voice calling integration is not configured.", Toast.LENGTH_SHORT).show() }) { Icon(Icons.Default.Call, contentDescription = "Call", tint = AdvanceChatTheme.Gold) }
                IconButton(onClick = { Toast.makeText(context, "Video calling integration is not configured.", Toast.LENGTH_SHORT).show() }) { Icon(Icons.Default.Videocam, contentDescription = "Video call", tint = AdvanceChatTheme.Gold) }
                Box {
                    IconButton(onClick = { showChatMenu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Chat options", tint = AdvanceChatTheme.Gold) }
                    DropdownMenu(expanded = showChatMenu, onDismissRequest = { showChatMenu = false }) {
                        DropdownMenuItem(text = { Text("Edit Contact Name", color = AdvanceChatTheme.White) }, onClick = {
                            showChatMenu = false
                            val vip = selectedChat?.members?.firstOrNull { it != userId }.orEmpty()
                            renameContactName = contacts.firstOrNull { it.id == vip }?.name
                                ?: directoryUsers.firstOrNull { it.id == vip }?.name.orEmpty()
                            showRenameContactDialog = vip.isNotBlank()
                        })
                        if (selectedChat!!.type == "GROUP") {
                            if (selectedChat!!.role == "Group Admin") {
                                DropdownMenuItem(text = { Text("Manage Group", color = AdvanceChatTheme.White) }, onClick = {
                                    showChatMenu = false
                                    groupNameInput = selectedChat!!.name
                                    groupIconInput = selectedChat!!.icon
                                    groupDescriptionInput = selectedChat!!.description
                                    showGroupManagementDialog = true
                                })
                            }
                            DropdownMenuItem(text = { Text("Leave Group", color = AdvanceChatTheme.White) }, onClick = {
                                showChatMenu = false
                                runAction {
                                    HubApi.leaveGroup(baseUrl, token, selectedChat!!.id)
                                    selectedChat = null
                                    loadChats()
                                }
                            })
                        }
                        DropdownMenuItem(text = { Text("Summarize Chat", color = AdvanceChatTheme.White) }, onClick = { showChatMenu = false; showAdvancedFeatures = true })
                        DropdownMenuItem(text = { Text("Translate Messages", color = AdvanceChatTheme.White) }, onClick = { showChatMenu = false; showAdvancedFeatures = true })
                        DropdownMenuItem(text = { Text("Mute Notifications", color = AdvanceChatTheme.White) }, onClick = { showChatMenu = false; showAdvancedFeatures = true })
                        DropdownMenuItem(text = { Text("Disappearing Messages", color = AdvanceChatTheme.White) }, onClick = { showChatMenu = false; showAdvancedFeatures = true })
                        DropdownMenuItem(text = { Text("Chat Lock", color = AdvanceChatTheme.White) }, onClick = { showChatMenu = false; showAdvancedFeatures = true })
                        DropdownMenuItem(text = { Text("Block VIP ID", color = AdvanceChatTheme.White) }, onClick = { showChatMenu = false; showAdvancedFeatures = true })
                        DropdownMenuItem(text = { Text("Report Contact", color = AdvanceChatTheme.White) }, onClick = { showChatMenu = false; showAdvancedFeatures = true })
                        DropdownMenuItem(text = { Text("Theme: Royal Emerald", color = AdvanceChatTheme.White) },
                            onClick = { applyUserThemeOverride("royal_emerald"); showChatMenu = false })
                        DropdownMenuItem(text = { Text("Theme: Midnight Blue", color = AdvanceChatTheme.White) },
                            onClick = { applyUserThemeOverride("midnight_blue"); showChatMenu = false })
                        DropdownMenuItem(text = { Text("Theme: Champagne Gold", color = AdvanceChatTheme.White) },
                            onClick = { applyUserThemeOverride("champagne"); showChatMenu = false })
                        DropdownMenuItem(text = { Text("Theme: Light Pearl", color = AdvanceChatTheme.White) },
                            onClick = { applyUserThemeOverride("light_pearl"); showChatMenu = false })
                        DropdownMenuItem(text = { Text("Use Admin Gender Default", color = AdvanceChatTheme.White) },
                            onClick = { applyUserThemeOverride(""); showChatMenu = false })
                    }
                }
            } else {
                TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text("←", color = AdvanceChatTheme.Gold, fontSize = 23.sp)
                }
                Column(Modifier.weight(1f)) {
                    Text("CHAT & COMMUNITY", color = AdvanceChatTheme.Gold, fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = 1.1.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = "Secure chat", tint = AdvanceChatTheme.Gold, modifier = Modifier.size(14.dp))
                        TextButton(onClick = { onOpenPersonalSettings(null) }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)) {
                            Text(if (userId == "admin") "Administrator" else "VIP ID: $userId", color = AdvanceChatTheme.GoldHighlight, fontSize = 10.sp)
                        }
                    }
                }
                Box {
                    IconButton(onClick = { showHubMenu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Chat & Community menu", tint = AdvanceChatTheme.Gold) }
                    DropdownMenu(expanded = showHubMenu, onDismissRequest = { showHubMenu = false }, modifier = Modifier.background(Color(0xFF132620))) {
                        DropdownMenuItem(text = { Text("Chat & Community Features", color = Color.White) }, onClick = { showHubMenu = false; showAdvancedFeatures = true })
                        DropdownMenuItem(text = { Text("AI Chat Settings", color = Color.White) }, onClick = { showHubMenu = false; showAdvancedFeatures = true })
                        DropdownMenuItem(text = { Text("Join Group with Invite Token", color = Color.White) }, onClick = { showHubMenu = false; showJoinGroupDialog = true })
                        DropdownMenuItem(text = { Text("AI Chat History", color = Color.White) }, onClick = {
                            showHubMenu = false
                            onOpenHistory()
                        })
                        DropdownMenuItem(text = { Text("Block List", color = Color.White) }, onClick = { showHubMenu = false; showAdvancedFeatures = true })
                        DropdownMenuItem(text = { Text("Theme: Royal Emerald", color = Color.White) },
                            onClick = { applyUserThemeOverride("royal_emerald"); showHubMenu = false })
                        DropdownMenuItem(text = { Text("Theme: Midnight Blue", color = Color.White) },
                            onClick = { applyUserThemeOverride("midnight_blue"); showHubMenu = false })
                        DropdownMenuItem(text = { Text("Theme: Champagne Gold", color = Color.White) },
                            onClick = { applyUserThemeOverride("champagne"); showHubMenu = false })
                        DropdownMenuItem(text = { Text("Theme: Light Pearl", color = Color.White) },
                            onClick = { applyUserThemeOverride("light_pearl"); showHubMenu = false })
                        DropdownMenuItem(text = { Text("Use Admin Gender Default", color = Color.White) },
                            onClick = { applyUserThemeOverride(""); showHubMenu = false })
                    }
                }
            }
        }
        if (selectedChat == null && !showIntro) {
            Surface(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 14.dp),
                shape = RoundedCornerShape(24.dp), color = AdvanceChatTheme.SearchBackground, border = AdvanceChatTheme.GoldBorder) {
                Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, contentDescription = "Search", tint = AdvanceChatTheme.Gold)
                    Spacer(Modifier.width(9.dp))
                    BasicTextField(value = searchQuery, onValueChange = { searchQuery = it },
                        modifier = Modifier.weight(1f), singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = AdvanceChatTheme.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(AdvanceChatTheme.Gold),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (searchQuery.isEmpty()) Text("Search contacts, groups, channels...", color = AdvanceChatTheme.SecondaryText, fontSize = 13.sp)
                                innerTextField()
                            }
                        })
                    if (searchQuery.isNotEmpty()) IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(32.dp)) {
                        Text("×", color = AdvanceChatTheme.Gold, fontSize = 20.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf("All", "Contacts", "Groups", "Channels", "Status", "Red Room").forEach { label ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { activeFilter = label }.padding(horizontal = 7.dp, vertical = 3.dp)) {
                        Text(label, color = if (activeFilter == label) Color.White else AdvanceChatTheme.SecondaryText,
                            fontSize = 12.sp, fontWeight = if (activeFilter == label) FontWeight.Bold else FontWeight.Normal)
                        if (activeFilter == label) Spacer(Modifier.padding(top = 4.dp).width(25.dp).height(2.dp).background(AdvanceChatTheme.Gold))
                    }
                }
            }
        }
        if (showIntro) {
            AdvanceChatWelcomeScreen(onContinue = {
                vault.put("hub_intro_seen_$userId", "true")
                showIntro = false
            })
        } else {
            Column(
                Modifier.weight(1f).fillMaxWidth()
                    .then(if (selectedChat == null) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(if (selectedChat == null) 12.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {


        if (activeBottomTab == "Pending" && selectedChat == null) {
            val pendingItems = chats.flatMap { chat -> loadHubPending(vault, userId, chat.id).map { row -> chat to row } }
            val pendingActions = loadHubPendingActions(vault, userId)
            Text("Pending delivery and management • ${pendingItems.size + pendingActions.size}", color = AdvanceChatTheme.Gold, fontWeight = FontWeight.Bold)
            pendingActions.forEach { action ->
                Surface(Modifier.fillMaxWidth(), color = AdvanceChatTheme.Card, shape = RoundedCornerShape(12.dp), border = AdvanceChatTheme.GoldBorder) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(action.kind.replace('_', ' '), color = AdvanceChatTheme.GoldHighlight, fontWeight = FontWeight.SemiBold)
                        Text("Group: ${action.chatId} • saved ${action.createdAt}", color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
                        Text(action.error.ifBlank { "Saved securely. Will retry when connection is available." }, color = AdvanceChatTheme.SecondaryText, fontSize = 11.sp)
                        TextButton(enabled = !busy && serverConnected, onClick = {
                            runAction {
                                executeHubPendingAction(baseUrl, token, action)
                                removeHubPendingAction(vault, userId, action.id)
                                loadChats()
                            }
                        }) { Text(if (serverConnected) "Retry" else "Waiting for connection", color = AdvanceChatTheme.Gold) }
                    }
                }
            }
            if (pendingItems.isEmpty() && pendingActions.isEmpty()) HubInfoCard("Nothing pending", "Koi message ya group management action server confirmation ka wait nahi kar raha.")
            pendingItems.forEach { (chat, row) ->
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable {
                        selectedChat = chat
                        activeBottomTab = "Chat"
                        activeFilter = "All"
                        runAction { loadMessages(chat) }
                    },
                    color = AdvanceChatTheme.Card, shape = RoundedCornerShape(12.dp), border = AdvanceChatTheme.GoldBorder
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(chat.name.ifBlank { "Conversation" }, color = AdvanceChatTheme.GoldHighlight, fontWeight = FontWeight.SemiBold)
                        Text(row.text.take(120), color = AdvanceChatTheme.White, fontSize = 12.sp, maxLines = 2)
                        Text("Pending • tap to open", color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
                    }
                }
            }
        }
        when {
            baseUrl.isBlank() -> HubInfoCard("Server URL missing", "Login screen par apne shared HTTPS server ka URL save karein. Admin backend deploy aur configure kare.")
            token.isBlank() -> HubInfoCard("Online account sign-in required", "Apne 7-digit ID aur password se shared server par register/login karein. Device-local account se multi-user Hub activate nahi hota.")
            !serverConnected -> HubInfoCard("Backend not connected", error.ifBlank { "Server reach nahi ho raha. HTTPS URL aur server deployment check karein." })
            else -> {
                if (selectedChat == null) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (activeFilter == "Red Room") {
                            VipRoomAccessCard(baseUrl, token) { roomChatId, roomName, expiresAt, serverNow ->
                                runAction {
                                    loadChats()
                                    val roomChat = chats.firstOrNull { it.id == roomChatId }
                                        ?: HubConversation(roomChatId, listOf(userId), "", "GROUP", roomName, "🔐")
                                    secretRoomChatId = roomChat.id
                                    secretRoomExpiresAt = expiresAt
                                    val serverRemaining = (parseHubTimestampMillis(expiresAt) - parseHubTimestampMillis(serverNow)).coerceAtLeast(0L)
                                    redRoomDeadlineElapsedMs = SystemClock.elapsedRealtime() + serverRemaining
                                    selectedChat = roomChat
                                    loadMessages(roomChat)
                                }
                            }
                        }
                        if (activeFilter == "All" && contacts.isEmpty() && chats.none { it.type == "GROUP" || it.members.size > 2 } && channels.isEmpty()) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 64.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("No contacts yet", color = AdvanceChatTheme.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text("Tap + to add a contact, group, or channel", color = AdvanceChatTheme.SecondaryText, fontSize = 12.sp)
                            }
                        }
                        contacts.filter { (activeFilter == "All" || activeFilter == "Contacts") && (it.name.contains(searchQuery, ignoreCase = true) || it.id.contains(searchQuery)) }.forEach { contact ->
                            val chat = chats.firstOrNull { contact.id in it.members }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AdvanceChatTheme.Card, border = AdvanceChatTheme.GoldBorder,
                                modifier = Modifier.fillMaxWidth().clickable(enabled = chat != null) {
                                    selectedChat = chat
                                    if (chat != null) runAction { loadMessages(chat) }
                                }
                            ) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(contact.name.take(1).uppercase(), color = Color(0xFFFFD58A), fontWeight = FontWeight.Bold, modifier = Modifier.offset(y = iconVerticalOffsetDp))
                                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                        Text(contact.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text("VIP ID: ${contact.id}", fontSize = 10.sp, color = AdvanceChatTheme.GoldHighlight)
                                    }
                                    Text(if (chat != null) "Open" else "Unavailable", color = AdvanceChatTheme.GoldHighlight, fontSize = 10.sp)
                                }
                            }
                        }
                        val unknownChats = chats.filter { chat ->
                            chat.type == "DIRECT" && chat.members.any { member -> member != userId && contacts.none { it.id == member } }
                        }.distinctBy { chat -> chat.members.filter { it != userId }.sorted().joinToString(":") }
                            .filter { activeFilter == "All" }
                            .filter { chat -> chat.members.any { it.contains(searchQuery) } || "unknown unsaved".contains(searchQuery, ignoreCase = true) }
                        unknownChats.forEach { chat ->
                            val vip = chat.members.firstOrNull { it != userId }.orEmpty()
                            Surface(shape = RoundedCornerShape(12.dp), color = AdvanceChatTheme.Card,
                                border = BorderStroke(1.dp, AdvanceChatTheme.Gold),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    selectedChat = chat
                                    runAction { loadMessages(chat) }
                                }) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("?", color = AdvanceChatTheme.GoldHighlight, fontWeight = FontWeight.Bold, modifier = Modifier.offset(y = iconVerticalOffsetDp))
                                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                        Text("Unknown / Unsaved", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text("VIP ID: $vip", fontSize = 10.sp, color = AdvanceChatTheme.GoldHighlight)
                                    }
                                    Text("Open", color = AdvanceChatTheme.GoldHighlight, fontSize = 10.sp)
                                }
                            }
                        }
                        val groupChats = chats.filter { activeFilter == "All" || activeFilter == "Groups" }.filter { it.type == "GROUP" || it.members.size > 2 }.filter { it.name.contains(searchQuery, ignoreCase = true) || it.members.any { member -> member.contains(searchQuery) } }
                        if (activeFilter == "Contacts" && contacts.isEmpty() && unknownChats.isEmpty()) {
                            HubInfoCard("No VIP Contact", "Abhi is account mein koi VIP contact available nahi hai.")
                        }
                        if (groupChats.isEmpty() && activeFilter == "Groups") {
                            HubInfoCard("No VIP Group", "Abhi koi VIP group available nahi hai.")
                        }
                        if (groupChats.isNotEmpty()) {
                            HorizontalDivider()
                            Text("Groups", color = AdvanceChatTheme.Gold, fontWeight = FontWeight.Bold)
                            groupChats.forEach { group ->
                                val title = group.name.ifBlank { vault.get("hub_chat_name_${group.id}").orEmpty().ifBlank { "Group • ${group.members.size} members" } }
                                val icon = group.icon.ifBlank { vault.get("hub_chat_icon_${group.id}").orEmpty().ifBlank { "👥" } }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = AdvanceChatTheme.Card, border = AdvanceChatTheme.GoldBorder,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        selectedChat = group
                                        runAction { loadMessages(group) }
                                    }
                                ) {
                                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        val groupPhoto = groupPhotos[group.id]
                                        if (groupPhoto != null) {
                                            AsyncImage(model = "data:${groupPhoto.optString("mimeType")};base64,${groupPhoto.optString("imageData")}",
                                                contentDescription = "Group photo", modifier = Modifier.size(34.dp).clip(RoundedCornerShape(50)), contentScale = ContentScale.Crop)
                                        } else {
                                            Text(icon, fontSize = 20.sp, color = AdvanceChatTheme.White, modifier = Modifier.offset(y = iconVerticalOffsetDp))
                                        }
                                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                                if (group.pinned) Text("📌", fontSize = 11.sp, color = AdvanceChatTheme.White)
                                                if (!group.mutedUntil.isNullOrBlank()) Text("🔕", fontSize = 11.sp, color = AdvanceChatTheme.White)
                                                if (group.locked) Icon(Icons.Default.Lock, contentDescription = "Locked chat", tint = AdvanceChatTheme.Gold, modifier = Modifier.size(13.dp))
                                            }
                                            Text("${group.members.size} members • ${group.role}", fontSize = 10.sp, color = AdvanceChatTheme.SecondaryText)
                                        }
                                        Text("Open", color = AdvanceChatTheme.GoldHighlight, fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                        if (showNewContact) {
                            HorizontalDivider()
                            Text("New Contact", color = AdvanceChatTheme.White, fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(
                                value = contactId, onValueChange = {
                                    contactId = it.filter(Char::isDigit).take(7)
                                    contactName = ""
                                    contactConfirmed = false
                                },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("7-digit VIP ID", color = AdvanceChatTheme.SecondaryText) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                            )
                            if (contactConfirmed) {
                                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(10.dp)) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                        Text("Confirm contact name", fontSize = 11.sp, color = AdvanceChatTheme.SecondaryText)
                                        Text(contactName, fontWeight = FontWeight.Bold, color = AdvanceChatTheme.White)
                                        Text("VIP ID: $contactId", fontSize = 11.sp, color = AdvanceChatTheme.White)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { contactConfirmed = false; contactName = "" }, modifier = Modifier.weight(1f)) { Text("Change ID", color = AdvanceChatTheme.White) }
                                    Button(enabled = !busy, onClick = {
                                        runAction {
                                            val id = HubApi.createChat(baseUrl, token, listOf(contactId))
                                            HubApi.saveContact(baseUrl, token, contactId, contactName)
                                            val updated = (contacts.filterNot { it.id == contactId } + HubContact(contactId, contactName))
                                            contacts = updated
                                            saveHubContacts(vault, userId, updated)
                                            loadChats()
                                            selectedChat = HubConversation(id, listOf(userId, contactId), "")
                                            loadMessages(selectedChat!!)
                                            contactId = ""; contactName = ""; contactConfirmed = false; showNewContact = false
                                        }
                                    }, modifier = Modifier.weight(1f)) { Text("Confirm & Add", color = AdvanceChatTheme.White) }
                                }
                            } else {
                                Button(enabled = contactId.length == 7 && contactId != userId && !busy, onClick = {
                                    runAction {
                                        val results = HubApi.searchUsers(baseUrl, token, contactId)
                                        val match = (0 until results.length()).mapNotNull { results.optJSONObject(it) }
                                            .firstOrNull { it.optString("userId") == contactId }
                                        require(match != null) { "Yeh 7-digit ID registered nahi mili." }
                                        contactName = match.optString("displayName").ifBlank { "User" }
                                        contactConfirmed = true
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("View Contact", color = AdvanceChatTheme.White) }
                            }
                            TextButton(onClick = { showNewContact = false; contactId = ""; contactName = ""; contactConfirmed = false }) { Text("Cancel", color = AdvanceChatTheme.White) }
                        }
                        if (activeFilter == "Channels" && channels.isEmpty()) {
                            HubInfoCard("No VIP Channel", "Abhi koi VIP channel available nahi hai.")
                        }
                        if (channels.isNotEmpty() && (activeFilter == "All" || activeFilter == "Channels")) {
                            HorizontalDivider()
                            Text("Channels", color = AdvanceChatTheme.Gold, fontWeight = FontWeight.Bold)
                            channels.filter { (activeFilter == "All" || activeFilter == "Channels") && it.optString("name").contains(searchQuery, ignoreCase = true) }.forEach { channel ->
                                Surface(shape = RoundedCornerShape(12.dp), color = AdvanceChatTheme.Card, border = AdvanceChatTheme.GoldBorder,
                                    modifier = Modifier.fillMaxWidth().clickable { selectedChannel = channel; selectedChat = null; runAction { loadChannelPosts(channel) } }) {
                                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(channel.optString("icon", "📢"), fontSize = 20.sp, color = AdvanceChatTheme.White)
                                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                            Text(channel.optString("name"), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Text(channel.optString("description"), fontSize = 10.sp, color = AdvanceChatTheme.SecondaryText)
                                        }
                                        Text(channel.optString("displayRole", "Member"), fontSize = 10.sp, color = AdvanceChatTheme.GoldHighlight)
                                    }
                                }
                            }
                        }
                        if (showNewChannel) {
                            HorizontalDivider()
                            Text("Create a Channel", color = AdvanceChatTheme.Gold, fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(channelName, { channelName = it.take(48) }, modifier = Modifier.fillMaxWidth(),
                                singleLine = true, label = { Text("Channel name", color = AdvanceChatTheme.SecondaryText) })
                            OutlinedTextField(channelDescription, { channelDescription = it.take(500) }, modifier = Modifier.fillMaxWidth(),
                                minLines = 2, maxLines = 3, label = { Text("Description (optional)", color = AdvanceChatTheme.SecondaryText) })
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                listOf("📢", "📚", "📰", "🎓", "⭐").forEach { icon ->
                                    FilterChip(selected = channelIcon == icon, onClick = { channelIcon = icon },
                                        label = { Text(icon, fontSize = 18.sp, color = AdvanceChatTheme.White) })
                                }
                            }
                            Button(enabled = !busy && channelName.trim().length >= 2, onClick = {
                                runAction {
                                    val created = HubApi.createChannel(baseUrl, token, channelName.trim(), channelDescription.trim(), channelIcon)
                                    channelName = ""; channelDescription = ""; channelIcon = "📢"; showNewChannel = false
                                    loadChannels()
                                    selectedChannel = created
                                    loadChannelPosts(created)
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Create Channel", color = AdvanceChatTheme.White) }
                            TextButton(onClick = { showNewChannel = false; channelName = ""; channelDescription = "" }) { Text("Cancel", color = AdvanceChatTheme.White) }
                        }
                        if (showNewGroup) {
                            HorizontalDivider()
                            Text("Create a private encrypted group", color = AdvanceChatTheme.Gold, fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(
                                value = groupName,
                                onValueChange = { groupName = it.take(48) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text("Group name", color = AdvanceChatTheme.SecondaryText) }
                            )
                            Text("Group icon", fontSize = 11.sp, color = AdvanceChatTheme.SecondaryText)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                listOf("👥", "⭐", "📚", "💬", "🛡️").forEach { icon ->
                                    FilterChip(selected = groupIcon == icon, onClick = { groupIcon = icon }, label = { Text(icon, fontSize = 18.sp, color = AdvanceChatTheme.White) })
                                }
                            }
                            Text("Select members (maximum 20)", fontSize = 11.sp, color = AdvanceChatTheme.SecondaryText)
                            directoryUsers.forEach { person ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        selectedGroupIds = if (person.id in selectedGroupIds) selectedGroupIds - person.id else selectedGroupIds + person.id
                                    }.padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = person.id in selectedGroupIds,
                                        onCheckedChange = { checked ->
                                            selectedGroupIds = if (checked) selectedGroupIds + person.id else selectedGroupIds - person.id
                                        },
                                        enabled = selectedGroupIds.size < 20 || person.id in selectedGroupIds
                                    )
                                    Column {
                                        Text(person.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AdvanceChatTheme.White)
                                        Text("VIP ID: ${person.id}", fontSize = 10.sp, color = AdvanceChatTheme.SecondaryText)
                                    }
                                }
                            }
                            Text("${selectedGroupIds.size}/20 members selected", fontSize = 10.sp, color = AdvanceChatTheme.SecondaryText)
                            Button(
                                enabled = !busy && groupName.isNotBlank() && selectedGroupIds.isNotEmpty() && selectedGroupIds.size <= 20,
                                onClick = {
                                    runAction {
                                        val ids = selectedGroupIds.toList()
                                        val id = HubApi.createChat(baseUrl, token, ids, groupName.trim(), groupIcon)
                                        loadChats()
                                        selectedChat = HubConversation(id, listOf(userId) + ids, "", "GROUP", groupName.trim(), groupIcon)
                                        loadMessages(selectedChat!!)
                                        groupName = ""; selectedGroupIds = emptySet(); groupIcon = "👥"; showNewGroup = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Create Group", color = AdvanceChatTheme.White) }
                            TextButton(onClick = { showNewGroup = false; groupName = ""; selectedGroupIds = emptySet() }) { Text("Cancel", color = AdvanceChatTheme.White) }
                        }
                    }
                }

                if (selectedChannel != null && selectedChat == null) {
                    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = AdvanceChatTheme.Card), border = AdvanceChatTheme.GoldBorder) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(selectedChannel!!.optString("icon", "📢"), fontSize = 24.sp, color = AdvanceChatTheme.White)
                                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                    Text(selectedChannel!!.optString("name"), fontWeight = FontWeight.Bold, color = AdvanceChatTheme.White)
                                    Text("Channel • ${selectedChannel!!.optString("memberCount", "1")} subscribers • ${selectedChannel!!.optString("displayRole", "Member")}",
                                        fontSize = 10.sp, color = AdvanceChatTheme.SecondaryText)
                                }
                                TextButton(onClick = { selectedChannel = null }) { Text("Close", color = AdvanceChatTheme.White) }
                            }
                            Text(selectedChannel!!.optString("description"), fontSize = 12.sp, color = AdvanceChatTheme.White)
                            if (leadershipSummary.isNotEmpty()) {
                                Text("CHANNEL LEADERSHIP", fontSize = 10.sp, color = AdvanceChatTheme.Gold, fontWeight = FontWeight.Bold)
                                leadershipSummary.forEach { Text(it, fontSize = 10.sp, color = AdvanceChatTheme.SecondaryText) }
                            }
                            val channelRole = selectedChannel!!.optString("displayRole", "Member")
                            if (channelRole == "Owner") {
                                OutlinedButton(onClick = {
                                    val next = if (selectedChannel!!.optString("memberIdsVisibility", "HIDDEN") == "SHOW") "HIDDEN" else "SHOW"
                                    queueGroupAction("CHANNEL_VISIBILITY", selectedChannel!!.optString("channelId"), JSONObject().put("visibility", next))
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Member IDs: ${selectedChannel!!.optString("memberIdsVisibility", "HIDDEN")} • Toggle visibility")
                                }
                                OutlinedTextField(leaderIdsInput, { leaderIdsInput = it }, modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Leader IDs (exactly 2 or 4, comma separated)") })
                                Button(enabled = !busy, onClick = {
                                    val ids = leaderIdsInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
                                    queueGroupAction("CHANNEL_LEADERS", selectedChannel!!.optString("channelId"), JSONObject().put("leaderIds", JSONArray(ids)))
                                    leaderIdsInput = ""
                                }, modifier = Modifier.fillMaxWidth()) { Text("Save Leader roster") }
                                OutlinedTextField(miniLeaderParentIdInput, { miniLeaderParentIdInput = it.filter(Char::isDigit).take(7) },
                                    modifier = Modifier.fillMaxWidth(), label = { Text("Leader ID for Mini Leader management") })
                            }
                            if (channelRole == "Leader" || channelRole == "Owner") {
                                OutlinedTextField(miniLeaderIdsInput, { miniLeaderIdsInput = it }, modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Mini Leader IDs (maximum 2, comma separated; blank removes all)") })
                                Button(enabled = !busy, onClick = {
                                    val ids = miniLeaderIdsInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
                                    val parentId = if (channelRole == "Owner") miniLeaderParentIdInput else null
                                    queueGroupAction("CHANNEL_MINI_LEADERS", selectedChannel!!.optString("channelId"),
                                        JSONObject().put("parentId", parentId.orEmpty()).put("userIds", JSONArray(ids)))
                                    miniLeaderIdsInput = ""
                                }, modifier = Modifier.fillMaxWidth()) { Text("Save Mini Leaders") }
                            }
                            if (channelRole == "Owner") {
                                OutlinedTextField(transferOwnerIdInput, { transferOwnerIdInput = it.filter(Char::isDigit).take(7) },
                                    modifier = Modifier.fillMaxWidth(), label = { Text("New Owner member ID") })
                                OutlinedButton(enabled = !busy && transferOwnerIdInput.length == 7, onClick = {
                                    runAction {
                                        HubApi.transferChannelOwnership(baseUrl, token, selectedChannel!!.optString("channelId"), transferOwnerIdInput)
                                        transferOwnerIdInput = ""
                                        selectedChannel = null
                                        loadChannels()
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Transfer ownership") }
                            } else {
                                OutlinedButton(enabled = !busy, onClick = {
                                    runAction {
                                        HubApi.leaveChannel(baseUrl, token, selectedChannel!!.optString("channelId"))
                                        selectedChannel = null
                                        loadChannels()
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Leave channel") }
                            }
                            Text("ENCRYPTED CHANNEL POSTS", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = AdvanceChatTheme.Gold)
                            channelPosts.forEach { post ->
                                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Posted by " + post.author, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                                            color = AdvanceChatTheme.Gold)
                                        if (post.mediaAttachment) {
                                            val localPath = channelMediaPreviews[post.id]
                                            if (localPath != null && File(localPath).exists()) {
                                                if (post.mimeType.startsWith("image/")) {
                                                    AsyncImage(model = File(localPath), contentDescription = post.originalName,
                                                        modifier = Modifier.fillMaxWidth().heightIn(max = 250.dp), contentScale = ContentScale.Fit)
                                                } else if (post.mimeType.startsWith("video/")) {
                                                    HubStatusVideo(localPath)
                                                }
                                            } else {
                                                Text("Media preview loading…", color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
                                            }
                                        }
                                        if (post.text.isNotBlank()) Text(post.text, fontSize = 12.sp, color = AdvanceChatTheme.White)
                                    }
                                }
                            }
                            if (selectedChannel!!.optString("role") == "OWNER" || selectedChannel!!.optString("role") == "ADMIN") {
                                OutlinedTextField(channelPostText, { channelPostText = it }, modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Write encrypted channel post / caption", color = AdvanceChatTheme.White) }, minLines = 2, maxLines = 5)
                                OutlinedButton(onClick = { channelMediaPicker.launch(arrayOf("image/*", "video/*")) },
                                    enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.AttachFile, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (channelMediaName.isBlank()) "Attach image or video" else channelMediaName)
                                }
                                if (channelMediaUri != null) {
                                    TextButton(onClick = { channelMediaUri = null; channelMediaName = ""; channelMediaMime = "" }) {
                                        Text("Remove selected media", color = AdvanceChatTheme.Gold)
                                    }
                                }
                                Button(enabled = (channelPostText.isNotBlank() || channelMediaUri != null) && !busy, onClick = {
                                    runAction {
                                        val channelId = selectedChannel!!.optString("channelId")
                                        val publicKeys = HubApi.channelRecipientPublicKeys(baseUrl, token, channelId)
                                        require(publicKeys.isNotEmpty()) { "Channel recipient public keys available nahi hain." }
                                        val mediaUri = channelMediaUri
                                        if (mediaUri != null) {
                                            require(channelMediaMime.startsWith("image/") || channelMediaMime.startsWith("video/")) {
                                                "Channel mein sirf image ya video attach kar sakte hain."
                                            }
                                            val original = withContext(Dispatchers.IO) { readBoundedAttachment(context, mediaUri, 25 * 1024 * 1024) }
                                            val encrypted = withContext(Dispatchers.Default) {
                                                MessageCrypto.encryptBytesForPublicKeys(original, publicKeys)
                                                    .put("contentType", channelMediaMime)
                                                    .put("originalName", channelMediaName)
                                            }
                                            HubApi.uploadChannelMedia(baseUrl, token, channelId, channelMediaName,
                                                encrypted.toString().toByteArray(Charsets.UTF_8), channelMediaMime, original.size.toLong())
                                        }
                                        if (channelPostText.isNotBlank()) {
                                            val textEnvelope = withContext(Dispatchers.Default) {
                                                MessageCrypto.encryptTextForPublicKeys(channelPostText, publicKeys)
                                            }
                                            HubApi.publishChannelPost(baseUrl, token, channelId, textEnvelope)
                                        }
                                        channelPostText = ""
                                        channelMediaUri = null
                                        channelMediaName = ""
                                        channelMediaMime = ""
                                        loadChannelPosts(selectedChannel!!)
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Publish encrypted post", color = AdvanceChatTheme.White) }
                            } else {
                                Text("Sirf channel owner/admin encrypted post publish kar sakta hai.",
                                    fontSize = 10.sp, color = AdvanceChatTheme.SecondaryText)
                            }
                            TextButton(onClick = { runAction { loadChannelPosts(selectedChannel!!) } }) { Text("Refresh posts", color = AdvanceChatTheme.White) }
                        }
                    }
                }

                if (selectedChat != null) {
                    val chatWallpaper = vault.get("hub_chat_wallpaper_" + selectedChat!!.id).orEmpty()
                    val chatSurface = AdvanceChatTheme.ChatBackground
                    Column(Modifier.fillMaxSize().background(chatSurface), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            val directPeerId = selectedChat!!.members.firstOrNull { it != userId }.orEmpty()
                            val directPeerName = contacts.firstOrNull { it.id == directPeerId }?.name
                                ?: directoryUsers.firstOrNull { it.id == directPeerId }?.name
                                ?: selectedChat!!.name.ifBlank { "Conversation" }
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = AdvanceChatTheme.Card,
                                border = AdvanceChatTheme.GoldBorder
                            ) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp)) {
                                    Text(directPeerName, color = AdvanceChatTheme.White, fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp, maxLines = 1)
                                    Text(
                                        if (selectedChat!!.type == "DIRECT" && directPeerId.isNotBlank()) "VIP ID: " + directPeerId else "Chat ID: " + selectedChat!!.id,
                                        color = AdvanceChatTheme.GoldHighlight, fontSize = 10.sp
                                    )
                                }
                            }
                            val customChatWallpaper = vault.get("hub_chat_wallpaper_uri_${selectedChat!!.id}")
                            if (!customChatWallpaper.isNullOrBlank()) {
                                AsyncImage(model = Uri.parse(customChatWallpaper), contentDescription = "Custom chat wallpaper",
                                    modifier = Modifier.fillMaxWidth().height(88.dp), contentScale = ContentScale.Crop)
                            }
                            if (showAdvancedFeatures) {
                                AdvanceChatFeaturesPanel(
                                    vault = vault, baseUrl = baseUrl, token = token, userId = userId,
                                    chatId = selectedChat!!.id, members = selectedChat!!.members,
                                    recentMessages = messages.map { it.authorId to it.text },
                                    unreadMessages = messages.filter { it.unread }.map { it.authorId to it.text },
                                    currentDraft = messageText,
                                    onDraft = { messageText = it },
                                    onClose = { showAdvancedFeatures = false },
                                    onIconChanged = { icon ->
                                        selectedChat = selectedChat!!.copy(icon = icon)
                                        refresh++
                                    },
                                    onLockChanged = { unlockedChatId = "" },
                                    features = featureFlags
                                )
                            }
                            if (decryptErrors > 0) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp).wrapContentHeight(),
                                    shape = RoundedCornerShape(14.dp), color = AdvanceChatTheme.Card, border = AdvanceChatTheme.GoldBorder
                                ) {
                                    Text(messageLoadStatus, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
                                        color = AdvanceChatTheme.SecondaryText, fontSize = 9.sp)
                                }
                            }
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                                state = hubMessageListState,
                                verticalArrangement = Arrangement.spacedBy(messageSpacingDp, Alignment.Bottom)
                            ) {
                                items(messages, key = { it.id }) { message ->
                                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                        val bubbleMaxWidth = maxWidth * 0.78f
                                        Surface(
                                        color = if (message.authorId == userId) outgoingBubble else incomingBubble,
                                        shape = if (message.authorId == userId) RoundedCornerShape(bubbleRadiusDp, bubbleRadiusDp, 4.dp, bubbleRadiusDp) else RoundedCornerShape(bubbleRadiusDp, bubbleRadiusDp, bubbleRadiusDp, 4.dp),
                                        border = BorderStroke(1.dp, if (message.authorId == userId) AdvanceChatTheme.OutgoingBorder else AdvanceChatTheme.IncomingBorder),
                                        modifier = Modifier.widthIn(max = bubbleMaxWidth)
                                            .align(if (message.authorId == userId) Alignment.CenterEnd else Alignment.CenterStart)
                                            .padding(end = if (message.authorId == userId) 12.dp else 0.dp)
                                            .pointerInput(message.id) {
                                                var swipeDistance = 0f
                                                detectHorizontalDragGestures(
                                                    onHorizontalDrag = { _, amount -> swipeDistance += amount },
                                                    onDragEnd = { if (swipeDistance > 72f) replyTarget = message; swipeDistance = 0f },
                                                    onDragCancel = { swipeDistance = 0f }
                                                )
                                            }
                                            .combinedClickable(onClick = {}, onLongClick = { activeMessageMenuId = message.id })
                                    ) {
                                        Column(Modifier.padding(if (message.authorId == userId) PaddingValues(horizontal = 12.dp, vertical = 8.dp) else PaddingValues(horizontal = 10.dp, vertical = 7.dp)), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            val senderName = if (message.authorId == userId) "YOU" else if (message.authorId == "admin") "ADMINISTRATOR" else {
                                                contacts.firstOrNull { it.id == message.authorId }?.name
                                                    ?: directoryUsers.firstOrNull { it.id == message.authorId }?.name
                                                    ?: "CONTACT ${message.authorId}"
                                            }
                                            Text(senderName, color = if (preset == "light_pearl") Color(0xFF176E58) else AdvanceChatTheme.Gold, fontWeight = FontWeight.Bold, fontSize = 9.sp)
                                            if (!message.fileId.isNullOrBlank() &&
                                                (message.mimeType.startsWith("image/") || message.mimeType.startsWith("video/"))) {
                                                val previewPath = attachmentPreviews[message.id]
                                                if (previewPath != null && File(previewPath).exists()) {
                                                    if (message.mimeType.startsWith("image/")) {
                                                        AsyncImage(model = File(previewPath), contentDescription = message.fileName ?: "Image attachment",
                                                            modifier = Modifier.fillMaxWidth().heightIn(max = 230.dp), contentScale = ContentScale.Fit)
                                                    } else {
                                                        HubStatusVideo(previewPath)
                                                    }
                                                } else {
                                                    TextButton(onClick = {
                                                        runAction {
                                                            val raw = HubApi.downloadFile(baseUrl, token, message.fileId!!)
                                                            val envelope = JSONObject(String(raw, Charsets.UTF_8))
                                                            val decrypted = withContext(Dispatchers.Default) { MessageCrypto.decryptBytes(vault, userId, envelope) }
                                                            val extension = message.mimeType.substringAfter("/", "bin").substringBefore(";").take(8)
                                                            val preview = File(context.cacheDir, "hub_preview_${message.id}.$extension")
                                                            withContext(Dispatchers.IO) { preview.writeBytes(decrypted) }
                                                            attachmentPreviews = attachmentPreviews + (message.id to preview.absolutePath)
                                                        }
                                                    }, enabled = !busy) {
                                                        Text(if (message.mimeType.startsWith("image/")) "Load image preview" else "Load and play video", color = AdvanceChatTheme.White)
                                                    }
                                                }
                                            }
                                            Text(message.text, fontSize = 13.sp, color = messageTextColor)
                                            translatedMessages[message.id]
                                                ?.takeIf { it.second == message.text }
                                                ?.let { translation ->
                                                    HorizontalDivider(color = AdvanceChatTheme.Gold.copy(alpha = 0.45f))
                                                    Text(
                                                        "TRANSLATED • ${translation.first}",
                                                        color = AdvanceChatTheme.GoldHighlight,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(translation.third, fontSize = 13.sp, color = Color(0xFFE5F5EA))
                                                }
                                            if (translatingMessageId == message.id) {
                                                Text("Translating…", color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
                                            }
                                            translationErrors[message.id]?.let { translationError ->
                                                Text(
                                                    "Translation unavailable: $translationError",
                                                    color = Color(0xFFFFA2A2),
                                                    fontSize = 10.sp,
                                                    maxLines = 3,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                )
                                            }
                                            if (message.text.contains("Encrypted message could not be opened", true) ||
                                                message.text.contains("encrypted envelope missing", true)) {
                                                TextButton(onClick = { refresh++ }, enabled = !busy) {
                                                    Text("Refresh messages", color = AdvanceChatTheme.White)
                                                }
                                            }
                                            if (message.text.contains("Encrypted message could not be opened", true)) {
                                                TextButton(onClick = { showKeyRestoreDialog = true }, enabled = !busy) {
                                                    Text("Re-sync Keys", color = AdvanceChatTheme.White)
                                                }
                                            }
                                            Row(Modifier.wrapContentWidth(Alignment.End), horizontalArrangement = Arrangement.End) {
                                                Column(horizontalAlignment = Alignment.End) {
                                                    val displayTime = formatHubTimestamp(message.createdAt)
                                                    Text(displayTime, color = Color.White.copy(alpha = 0.65f), fontSize = 9.sp)
                                                    if (message.authorId == userId) Text(
                                                        when (message.deliveryStatus) {
                                                            "Pending" -> "Pending"
                                                            "Failed" -> "Failed ⚠"
                                                            "Read" -> "✓✓ Read"
                                                            "Delivered" -> "✓✓ Delivered"
                                                            else -> "✓ Sent"
                                                        },
                                                        color = when (message.deliveryStatus) {
                                                            "Failed" -> Color(0xFFFFA2A2)
                                                            "Read" -> Color(0xFF62DDA7)
                                                            else -> AdvanceChatTheme.GoldHighlight
                                                        },
                                                        fontSize = 9.sp)
                                                    if (message.deliveryError.isNotBlank()) Text(message.deliveryError, color = Color(0xFFFFA2A2), fontSize = 9.sp, maxLines = 3)
                                                }
                                                if (message.authorId == userId && message.deliveryStatus in listOf("Delivered", "Read")) {
                                                    Icon(Icons.Default.DoneAll, contentDescription = "Message delivery status",
                                                        tint = if (message.deliveryStatus == "Read") Color(0xFF34B7F1) else AdvanceChatTheme.Gold,
                                                        modifier = Modifier.size(15.dp))
                                                }
                                            }
                                            if (Regex("(?i)(https?://|www\\.)").containsMatchIn(message.text)) {
                                                val unsafeLink = Regex("(?i)http://|bit\\.ly|tinyurl\\.com|t\\.co/").containsMatchIn(message.text)
                                                Text(if (unsafeLink) "⚠ Link detected • verify the sender and destination before opening." else "🔗 Link detected • check the domain before opening.",
                                                    fontSize = 10.sp, color = if (unsafeLink) Color(0xFFFFC66D) else AdvanceChatTheme.SecondaryText)
                                            }
                                            if (!message.fileId.isNullOrBlank()) {
                                                TextButton(onClick = {
                                                    runAction {
                                                        val raw = HubApi.downloadFile(baseUrl, token, message.fileId)
                                                        val envelope = JSONObject(String(raw, Charsets.UTF_8))
                                                        val backupDirectory = File(context.filesDir, "hub-backup").apply { mkdirs() }
                                                        val safeName = (message.fileName ?: "received-file.bin").replace(Regex("[^A-Za-z0-9._-]"), "_")
                                                        val encryptedBackup = File(backupDirectory, "${message.id}_${safeName}.spenc")
                                                        withContext(Dispatchers.IO) { encryptedBackup.writeBytes(raw) }
                                                        val decrypted = withContext(Dispatchers.Default) { MessageCrypto.decryptBytes(vault, userId, envelope) }
                                                        val exportDirectory = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS), "Shahzad premium")
                                                        exportDirectory.mkdirs()
                                                        val output = File(exportDirectory, safeName)
                                                        withContext(Dispatchers.IO) { output.writeBytes(decrypted) }
                                                        Toast.makeText(context,
                                                            "Encrypted local backup saved. Decrypted copy exported: ${output.name}",
                                                            Toast.LENGTH_LONG).show()
                                                    }
                                                }) { Text("Download & decrypt attachment", color = AdvanceChatTheme.White) }
                                            }
                                            if (editingMessage == message.id) {
                                                OutlinedTextField(editText, { editText = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Edit message", color = AdvanceChatTheme.White) })
                                                Row {
                                                    TextButton(onClick = { editingMessage = null }) { Text("Cancel", color = AdvanceChatTheme.White) }
                                                    Button(onClick = {
                                                        runAction {
                                                            val keys = getRecipientKeys(selectedChat!!.members)
                                                            val envelope = withContext(Dispatchers.Default) { MessageCrypto.encryptText(editText, keys) }
                                                            HubApi.editMessage(baseUrl, token, message.id, envelope)
                                                            editingMessage = null
                                                            loadMessages(selectedChat!!)
                                                        }
                                                    }, enabled = editText.isNotBlank()) { Text("Save", color = AdvanceChatTheme.White) }
                                                }
                                            }

                                            DropdownMenu(
                                                expanded = activeMessageMenuId == message.id,
                                                onDismissRequest = { activeMessageMenuId = null },
                                                modifier = Modifier.background(Color(0xFF132620))
                                            ) {
                                                DropdownMenuItem(text = { Text("Copy", color = AdvanceChatTheme.White) }, onClick = {
                                                    clipboard.setText(AnnotatedString(message.text)); activeMessageMenuId = null
                                                })
                                                DropdownMenuItem(text = { Text(if (activeSpeechMessageId == message.id) "Stop Voice" else "Voice / Read Aloud", color = AdvanceChatTheme.White) }, onClick = {
                                                    activeMessageMenuId = null
                                                    if (activeSpeechMessageId == message.id) {
                                                        speechEngine.stop(); activeSpeechMessageId = null
                                                    } else if (ttsReady) {
                                                        speechEngine.stop()
                                                        val locale = messageSpeechLocale(message.text)
                                                        val languageStatus = speechEngine.setLanguage(locale)
                                                        if (languageStatus == TextToSpeech.LANG_MISSING_DATA || languageStatus == TextToSpeech.LANG_NOT_SUPPORTED) {
                                                            Toast.makeText(context, "Is device par ${locale.displayLanguage} voice installed/supported nahi hai.", Toast.LENGTH_LONG).show()
                                                        } else {
                                                            activeSpeechMessageId = message.id
                                                            speechEngine.speak(message.text, TextToSpeech.QUEUE_FLUSH, null, message.id)
                                                        }
                                                    } else Toast.makeText(context, "Android Text-to-Speech abhi ready nahi.", Toast.LENGTH_SHORT).show()
                                                })
                                                DropdownMenuItem(text = { Text("Translate selected message", color = AdvanceChatTheme.White) }, onClick = {
                                                    translationTargetMessageId = message.id
                                                    activeMessageMenuId = null
                                                    showChatMenu = false
                                                    showAdvancedFeatures = false
                                                    showMessageTranslationLanguages = true
                                                })
                                                DropdownMenuItem(text = { Text("Reply", color = AdvanceChatTheme.White) }, onClick = {
                                                    messageText = "Reply: ${message.text.take(100)} — "
                                                    activeMessageMenuId = null
                                                })
                                                DropdownMenuItem(text = { Text(if (message.starred) "Remove Saved Message" else "Save Message", color = AdvanceChatTheme.White) }, onClick = {
                                                    activeMessageMenuId = null
                                                    runAction {
                                                        HubApi.updateMessageState(baseUrl, token, message.id, starred = !message.starred)
                                                        loadMessages(selectedChat!!)
                                                    }
                                                })
                                                if (message.authorId == userId) {
                                                    DropdownMenuItem(text = { Text("Edit", color = AdvanceChatTheme.White) }, onClick = {
                                                        activeMessageMenuId = null; editingMessage = message.id; editText = message.text
                                                    })
                                                    DropdownMenuItem(text = { Text("Delete for everyone", color = AdvanceChatTheme.White) }, onClick = {
                                                        activeMessageMenuId = null
                                                        runAction {
                                                            HubApi.deleteMessage(baseUrl, token, message.id)
                                                            vault.remove("hub_message_envelope_${message.id}")
                                                            ChatHistoryStore.remove(vault, userId, "hub_${message.id}")
                                                            loadMessages(selectedChat!!)
                                                        }
                                                    })
                                                } else {
                                                    DropdownMenuItem(text = { Text("Like", color = AdvanceChatTheme.White) }, onClick = {
                                                        activeMessageMenuId = null; runAction { HubApi.react(baseUrl, token, message.id, "thumbs_up") }
                                                    })
                                                    DropdownMenuItem(text = { Text("Dislike", color = AdvanceChatTheme.White) }, onClick = {
                                                        activeMessageMenuId = null; runAction { HubApi.react(baseUrl, token, message.id, "thumbs_down") }
                                                    })
                                                    DropdownMenuItem(text = { Text("Comment", color = AdvanceChatTheme.White) }, onClick = {
                                                        activeMessageMenuId = null; reactionTarget = message.id
                                                    })
                                                }
                                            }
                                        }
                                        }
                                    }
                                }
                            }
                            if (!isNearLatestMessage && messages.isNotEmpty()) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                                    FilledTonalButton(
                                        onClick = { scope.launch { hubMessageListState.animateScrollToItem(messages.lastIndex) } },
                                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = AdvanceChatTheme.Card, contentColor = AdvanceChatTheme.GoldHighlight)
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Jump to Latest")
                                    }
                                }
                            }
                            replyTarget?.let { quoted ->
                                Surface(modifier = Modifier.fillMaxWidth(), color = AdvanceChatTheme.Card,
                                    shape = RoundedCornerShape(12.dp), border = AdvanceChatTheme.GoldBorder) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("Replying to " + if (quoted.authorId == "admin") "Administrator" else "VIP ID: ${quoted.authorId}", color = AdvanceChatTheme.Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            Text(quoted.text.take(120), color = AdvanceChatTheme.SecondaryText, fontSize = 11.sp, maxLines = 2)
                                        }
                                        TextButton(onClick = { replyTarget = null }) { Text("Cancel") }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                listOf("Thanks!", "Okay, noted.", "I will reply soon.").forEach { quick ->
                                    TextButton(onClick = { messageText = quick }, enabled = !busy,
                                        contentPadding = PaddingValues(horizontal = 5.dp)) {
                                        Text(quick, color = AdvanceChatTheme.GoldHighlight, fontSize = 10.sp)
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("AI Tone Fixer", color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
                                listOf("Polite", "Formal", "Short / casual").forEach { tone ->
                                    TextButton(onClick = { applyMessageTone(tone) }, enabled = !busy,
                                        contentPadding = PaddingValues(horizontal = 4.dp)) {
                                        Text(tone, color = AdvanceChatTheme.Gold, fontSize = 10.sp)
                                    }
                                }
                            }
                            Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(30.dp),
                                color = Color(0xFF10241C), border = AdvanceChatTheme.GoldBorder) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { messageText += "🙂" }, contentPadding = PaddingValues(horizontal = 5.dp)) {
                                        Text("☺", color = AdvanceChatTheme.GoldHighlight, fontSize = 20.sp)
                                    }
                                    BasicTextField(value = messageText, onValueChange = { messageText = it },
                                        modifier = Modifier.weight(1f).padding(horizontal = 3.dp),
                                        singleLine = true,
                                        decorationBox = { innerTextField ->
                                            Box {
                                                if (messageText.isEmpty()) Text("Type a message", color = AdvanceChatTheme.SecondaryText, fontSize = 13.sp)
                                                innerTextField()
                                            }
                                        },
                                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp),
                                        cursorBrush = SolidColor(AdvanceChatTheme.Gold),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(onSend = { sendChatMessage() }))
                                    IconButton(enabled = !busy, onClick = {
                                        if (listening) { speechRecognizer?.stopListening(); listening = false }
                                        else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startVoiceCapture()
                                        else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                                    }, modifier = Modifier.size(38.dp)) {
                                        Icon(if (listening) Icons.Default.Stop else Icons.Default.Mic,
                                            contentDescription = if (listening) "Stop voice input" else "Voice to text", tint = AdvanceChatTheme.GoldHighlight)
                                    }
                                    IconButton(onClick = { filePicker.launch(arrayOf("*/*")) },
                                        enabled = !busy && (!featureFlagsLoaded || (featureFlags.optBoolean("chat_messages", true) && featureFlags.optBoolean("files_attachments", true))),
                                        modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Default.AttachFile, contentDescription = "Attach encrypted file", tint = AdvanceChatTheme.GoldHighlight)
                                    }
                                    Button(enabled = messageText.isNotBlank() && !busy && (!featureFlagsLoaded || featureFlags.optBoolean("chat_messages", true)),
                                         onClick = { sendChatMessage() }, modifier = Modifier.size(43.dp).shadow(8.dp, RoundedCornerShape(50), ambientColor = AdvanceChatTheme.Gold, spotColor = AdvanceChatTheme.Gold),
                                        shape = RoundedCornerShape(50), contentPadding = PaddingValues(0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = AdvanceChatTheme.Gold, contentColor = Color(0xFF081B12))) {
                                        Icon(Icons.Default.Send, contentDescription = "Send message")
                                    }
                                }
                            }
                            if (uploadingFileName.isNotBlank()) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Uploading $uploadingFileName • ${(uploadProgress * 100).toInt()}%",
                                        color = AdvanceChatTheme.GoldHighlight, fontSize = 10.sp)
                                    LinearProgressIndicator(progress = { uploadProgress.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                }

                if (selectedChat == null && activeFilter == "Status") {
                Card(Modifier.fillMaxWidth().wrapContentHeight(), shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = AdvanceChatTheme.Card), border = AdvanceChatTheme.GoldBorder) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!showStatusComposer) {
                            OutlinedButton(onClick = { showStatusComposer = true }, modifier = Modifier.fillMaxWidth(),
                                border = AdvanceChatTheme.GoldBorder) {
                                Icon(Icons.Default.Add, contentDescription = null, tint = AdvanceChatTheme.Gold)
                                Spacer(Modifier.width(6.dp))
                                Text("+ Add Status", color = AdvanceChatTheme.Gold)
                            }
                        }
                        if (showStatusComposer) {
                        Text("Create Status", color = AdvanceChatTheme.Gold, fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = { statusMediaPicker.launch(arrayOf("image/*", "video/*")) },
                            modifier = Modifier.fillMaxWidth().height(46.dp), enabled = !busy,
                            shape = RoundedCornerShape(22.dp), border = AdvanceChatTheme.GoldBorder,
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = AdvanceChatTheme.Card, contentColor = AdvanceChatTheme.White)) {
                            Icon(Icons.Default.AttachFile, contentDescription = null, tint = AdvanceChatTheme.Gold)
                            Spacer(Modifier.width(6.dp))
                            Text(if (statusMediaName.isBlank()) "Choose picture or video" else "Change media", color = AdvanceChatTheme.White)
                        }
                        if (statusMediaName.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(statusMediaName.take(40), Modifier.weight(1f), fontSize = 11.sp,
                                    color = AdvanceChatTheme.SecondaryText)
                                TextButton(onClick = { statusMediaUri = null; statusMediaName = ""; statusMediaMime = "" }) { Text("Remove", color = AdvanceChatTheme.Gold) }
                            }
                        }
                        OutlinedTextField(statusText, { statusText = it }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                            label = { Text("Text status / caption", color = AdvanceChatTheme.SecondaryText) })
                        Text("Who can view this status?", color = AdvanceChatTheme.White, fontWeight = FontWeight.SemiBold)
                        listOf("ALL" to "All Viewers", "PRIVATE" to "Only Me", "SELECTED" to "Few").forEach { (code, label) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = statusVisibility == code, onClick = {
                                    statusVisibility = code
                                    if (code != "SELECTED") selectedStatusContactIds = emptySet()
                                    else showStatusPicker = true
                                })
                                Text(label, color = AdvanceChatTheme.White)
                            }
                        }
                        if (statusVisibility == "SELECTED") {
                            OutlinedButton(onClick = { showStatusPicker = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Choose viewers • ${selectedStatusContactIds.size} selected", color = AdvanceChatTheme.White)
                            }
                        }
                        Button(enabled = (statusText.isNotBlank() || statusMediaUri != null) && !busy &&
                            (!featureFlagsLoaded || featureFlags.optBoolean("statuses", true)), onClick = {
                            runAction {
                                val selected = when (statusVisibility) {
                                    "PRIVATE" -> emptyList()
                                    "SELECTED" -> selectedStatusContactIds.toList()
                                    else -> contacts.map { it.id }.filter { it != userId }.distinct()
                                }
                                if (statusVisibility == "SELECTED") require(selected.isNotEmpty()) {
                                    "Few ke liye kam az kam ek viewer select karein."
                                }
                                val keys = getRecipientKeys(selected, enforceVerifiedContacts = statusVisibility != "ALL")
                                val envelope = if (statusMediaUri != null) {
                                    val bytes = withContext(Dispatchers.IO) { readBoundedAttachment(context, statusMediaUri!!, 14 * 1024 * 1024) }
                                    withContext(Dispatchers.Default) { MessageCrypto.encryptBytes(bytes, keys) }
                                        .put("contentType", statusMediaMime)
                                        .put("originalName", statusMediaName)
                                        .put("captionEnvelope", if (statusText.isNotBlank()) withContext(Dispatchers.Default) { MessageCrypto.encryptText(statusText, keys) } else JSONObject.NULL)
                                } else withContext(Dispatchers.Default) { MessageCrypto.encryptText(statusText, keys) }
                                HubApi.publishStatus(baseUrl, token, envelope, statusVisibility, selected)
                                ChatHistoryStore.append(vault, "hub_status", statusText.ifBlank { statusMediaName }, userId)
                                statusText = ""; statusMediaUri = null; statusMediaName = ""; statusMediaMime = ""; showStatusComposer = false
                                selectedStatusContactIds = emptySet()
                                loadStatuses()
                            }
                        }, modifier = Modifier.fillMaxWidth().height(46.dp)) { Text("Publish Status", color = AdvanceChatTheme.White) }
                        Text("All Viewers sirf saved contacts ko, Only Me sirf aapko, aur Few sirf selected saved contacts ko dikhata hai.",
                            fontSize = 10.sp, color = AdvanceChatTheme.SecondaryText)
                        TextButton(onClick = { showStatusComposer = false }) { Text("Cancel", color = AdvanceChatTheme.Gold) }
                        }
                        if (statuses.isNotEmpty()) {
                            Text("Visible statuses", color = AdvanceChatTheme.Gold, fontWeight = FontWeight.SemiBold)
                            statuses.forEach { status ->
                                val ownerName = contacts.firstOrNull { it.id == status.ownerId }?.name
                                    ?: directoryUsers.firstOrNull { it.id == status.ownerId }?.name
                                    ?: status.ownerId
                                Surface(shape = RoundedCornerShape(14.dp), color = AdvanceChatTheme.Card,
                                    border = BorderStroke(if (status.viewedByMe) 1.dp else 2.dp,
                                        if (status.viewedByMe) Color(0xFF806B42) else AdvanceChatTheme.Gold),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        runAction {
                                            HubApi.markStatusViewed(baseUrl, token, status.id)
                                            statuses = statuses.map { if (it.id == status.id) it.copy(viewedByMe = true) else it }
                                            selectedStatusViewer = status.copy(viewedByMe = true)
                                        }
                                    }) {
                                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (status.mediaPath != null && status.mediaMime.startsWith("image/")) {
                                            AsyncImage(model = File(status.mediaPath), contentDescription = "Status preview",
                                                modifier = Modifier.size(104.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                                        } else Box(Modifier.size(104.dp).background(Color(0xFF172B21), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                            Text(if (status.mediaMime.startsWith("video/")) "▶" else if (status.mediaMime.startsWith("image/")) "▧" else "Aa", color = AdvanceChatTheme.GoldHighlight, fontSize = 22.sp)
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Surface(shape = RoundedCornerShape(50), color = Color(0xFF5A421B),
                                                    border = BorderStroke(1.dp, AdvanceChatTheme.Gold)) {
                                                    Box(Modifier.size(25.dp), contentAlignment = Alignment.Center) {
                                                        Text(ownerName.take(1).uppercase(), color = AdvanceChatTheme.GoldHighlight,
                                                            fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                                    }
                                                }
                                                Text(if (status.ownerId == userId) "YOUR STATUS" else ownerName,
                                                    fontSize = 10.sp, color = Color(0xFFFFD58A), fontWeight = FontWeight.Bold)
                                            }
                                            Text("VIP ID: ${status.ownerId}", fontSize = 9.sp, color = AdvanceChatTheme.SecondaryText)
                                            Text(status.text.ifBlank { status.mediaName.ifBlank { "Media status" } }.take(90),
                                                fontSize = 12.sp, maxLines = 2, color = AdvanceChatTheme.White)
                                            Text(formatHubTimestamp(status.createdAt), fontSize = 9.sp, color = AdvanceChatTheme.SecondaryText)
                                        }
                                        Text("›", color = AdvanceChatTheme.Gold, fontSize = 22.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                }
                
            }
        }

            }
            if (selectedChat == null) Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Box(Modifier.size(52.dp).shadow(8.dp, RoundedCornerShape(18.dp), ambientColor = AdvanceChatTheme.Gold, spotColor = AdvanceChatTheme.Gold).background(Brush.linearGradient(listOf(Color(0xFFF3D574), Color(0xFFD4AF37), Color(0xFFA67C1E))), RoundedCornerShape(18.dp)).border(AdvanceChatTheme.GoldBorder, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                        IconButton(onClick = { showCreateMenu = true }, modifier = Modifier.size(52.dp)) {
                            Icon(Icons.Default.Add, contentDescription = "Create new content, group or channel", tint = Color(0xFF081B12))
                        }
                    }
                    DropdownMenu(expanded = showCreateMenu, onDismissRequest = { showCreateMenu = false }) {
                        DropdownMenuItem(text = {
                            Surface(color = AdvanceChatTheme.Card, shape = RoundedCornerShape(10.dp), border = AdvanceChatTheme.GoldBorder) {
                                Row(Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Add, contentDescription = null, tint = AdvanceChatTheme.Gold)
                                    Spacer(Modifier.width(8.dp))
                                    Text("New Contact", color = AdvanceChatTheme.White)
                                }
                            }
                        }, onClick = {
                            showCreateMenu = false
                            selectedChat = null
                            selectedChannel = null
                            showNewContact = true
                            showNewGroup = false
                            showNewChannel = false
                            contactId = ""
                            contactName = ""
                            contactConfirmed = false
                        })
                        DropdownMenuItem(text = {
                            Surface(color = AdvanceChatTheme.Card, shape = RoundedCornerShape(10.dp), border = AdvanceChatTheme.GoldBorder) {
                                Row(Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Group, contentDescription = null, tint = AdvanceChatTheme.Gold)
                                    Spacer(Modifier.width(8.dp))
                                    Text("New group", color = AdvanceChatTheme.White)
                                }
                            }
                        }, onClick = {
                            showCreateMenu = false
                            selectedChat = null
                            selectedChannel = null
                            showNewGroup = true
                            showNewChannel = false
                            showNewContact = false
                        })
                        DropdownMenuItem(text = {
                            Surface(color = AdvanceChatTheme.Card, shape = RoundedCornerShape(10.dp), border = AdvanceChatTheme.GoldBorder) {
                                Row(Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Campaign, contentDescription = null, tint = AdvanceChatTheme.Gold)
                                    Spacer(Modifier.width(8.dp))
                                    Text("New channel", color = AdvanceChatTheme.White)
                                }
                            }
                        }, onClick = {
                            showCreateMenu = false
                            selectedChat = null
                            selectedChannel = null
                            showNewChannel = true
                            showNewGroup = false
                            showNewContact = false
                        })
                    }
                }
            }
        }
        }

        if (selectedChat == null && !showIntro) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("Chat", "Groups", "Channels", "Leadership", "Pending").forEach { tab ->
                    val selected = activeBottomTab == tab
                    TextButton(onClick = {
                        activeBottomTab = tab
                        activeFilter = when (tab) {
                            "Groups" -> "Groups"
                            "Channels", "Leadership" -> "Channels"
                            "Pending" -> "Pending"
                            else -> "All"
                        }
                    }, contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(tab, color = if (selected) AdvanceChatTheme.Gold else AdvanceChatTheme.SecondaryText,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, fontSize = 11.sp)
                            if (selected) Spacer(Modifier.width(22.dp).height(2.dp).background(AdvanceChatTheme.Gold))
                        }
                    }
                }
            }
        }
        if (showRenameContactDialog) {
            val renameVipId = selectedChat?.members?.firstOrNull { it != userId }.orEmpty()
            AlertDialog(
                onDismissRequest = { showRenameContactDialog = false },
                title = { Text("Edit Contact Name") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Yeh naam sirf aapke account ke contacts mein save hoga.")
                        OutlinedTextField(
                            value = renameContactName,
                            onValueChange = { renameContactName = it.take(60) },
                            singleLine = true,
                            label = { Text("Contact name") }
                        )
                        Text("VIP ID: $renameVipId", fontSize = 11.sp, color = AdvanceChatTheme.SecondaryText)
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = renameVipId.isNotBlank() && renameContactName.trim().length >= 2 && !busy,
                        onClick = {
                            val name = renameContactName.trim()
                            val updated = (contacts.filterNot { it.id == renameVipId } + HubContact(renameVipId, name))
                            contacts = updated
                            saveHubContacts(vault, userId, updated)
                            showRenameContactDialog = false
                            runAction { HubApi.saveContact(baseUrl, token, renameVipId, name) }
                        }
                    ) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { showRenameContactDialog = false }) { Text("Cancel") }
                }
            )
        }

        if (showJoinGroupDialog) {
            AlertDialog(
                onDismissRequest = { showJoinGroupDialog = false },
                title = { Text("Join a Group", color = AdvanceChatTheme.Gold) },
                text = {
                    OutlinedTextField(
                        value = groupInviteTokenInput,
                        onValueChange = { groupInviteTokenInput = it.trim().take(128) },
                        label = { Text("Seven-day invite token") },
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(enabled = !busy && groupInviteTokenInput.length >= 32, onClick = {
                        runAction {
                            HubApi.acceptGroupInvite(baseUrl, token, groupInviteTokenInput)
                            groupInviteTokenInput = ""
                            showJoinGroupDialog = false
                            loadChats()
                        }
                    }) { Text("Join Group", color = AdvanceChatTheme.Gold) }
                },
                dismissButton = { TextButton(onClick = { showJoinGroupDialog = false }) { Text("Cancel") } },
                containerColor = AdvanceChatTheme.BackgroundBottom
            )
        }

        if (showGroupManagementDialog && selectedChat?.type == "GROUP") {
            val groupId = selectedChat!!.id
            AlertDialog(
                onDismissRequest = { showGroupManagementDialog = false },
                title = { Text("Group Admin Controls", color = AdvanceChatTheme.Gold) },
                text = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Server checks Group Admin permission for every action.", color = AdvanceChatTheme.SecondaryText, fontSize = 11.sp)
                        OutlinedTextField(groupNameInput, { groupNameInput = it.take(48) }, modifier = Modifier.fillMaxWidth(), label = { Text("Group name") })
                        OutlinedTextField(groupIconInput, { groupIconInput = it.take(12) }, modifier = Modifier.fillMaxWidth(), label = { Text("Group icon") })
                        OutlinedTextField(groupDescriptionInput, { groupDescriptionInput = it.take(500) }, modifier = Modifier.fillMaxWidth(), label = { Text("Group details") }, minLines = 2, maxLines = 4)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            groupPhotoUri?.let { photo -> AsyncImage(model = photo, contentDescription = "Selected group photo", modifier = Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) }
                            OutlinedButton(enabled = !busy, onClick = { groupPhotoPicker.launch(arrayOf("image/jpeg", "image/png", "image/webp")) }) {
                                Text(if (groupPhotoUri == null) "Choose group photo" else "Change photo")
                            }
                        }
                        Text("JPEG, PNG or WebP • maximum 512 KB", color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
                        Button(enabled = !busy && groupNameInput.isNotBlank(), onClick = {
                            val photoUri = groupPhotoUri
                            val payload = JSONObject().put("name", groupNameInput.trim())
                                .put("icon", groupIconInput.ifBlank { "👥" }).put("description", groupDescriptionInput.trim())
                            if (photoUri == null) {
                                queueGroupAction("GROUP_DETAILS", groupId, payload)
                            } else {
                                runAction {
                                    HubApi.updateGroupDetails(baseUrl, token, groupId, groupNameInput.trim(), groupIconInput.ifBlank { "👥" }, groupDescriptionInput.trim())
                                    val bytes = withContext(Dispatchers.IO) { readBoundedAttachment(context, photoUri, 512 * 1024) }
                                    require(groupPhotoMime in setOf("image/jpeg", "image/png", "image/webp")) { "Unsupported group photo format." }
                                    val encoded = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                                    HubApi.uploadGroupPhoto(baseUrl, token, groupId, groupPhotoMime, encoded)
                                    groupPhotoUri = null
                                    loadChats()
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Save group details and photo") }
                        HorizontalDivider()
                        OutlinedTextField(groupMemberIdInput, { groupMemberIdInput = it.filter(Char::isDigit).take(7) }, modifier = Modifier.fillMaxWidth(), label = { Text("Member VIP ID") })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = !busy && groupMemberIdInput.length == 7, onClick = {
                                queueGroupAction("GROUP_ADD_MEMBERS", groupId, JSONObject().put("userIds", JSONArray().put(groupMemberIdInput)))
                                 groupMemberIdInput = ""
                            }, modifier = Modifier.weight(1f)) { Text("Add member") }
                            OutlinedButton(enabled = !busy && groupMemberIdInput.length == 7, onClick = {
                                queueGroupAction("GROUP_REMOVE_MEMBER", groupId, JSONObject().put("userId", groupMemberIdInput))
                                groupMemberIdInput = ""
                            }, modifier = Modifier.weight(1f)) { Text("Remove member") }
                        }
                        HorizontalDivider()
                        OutlinedTextField(groupAdminIdInput, { groupAdminIdInput = it.filter(Char::isDigit).take(7) }, modifier = Modifier.fillMaxWidth(), label = { Text("Existing member VIP ID") })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = !busy && groupAdminIdInput.length == 7, onClick = {
                                queueGroupAction("GROUP_APPOINT_ADMIN", groupId, JSONObject().put("userId", groupAdminIdInput))
                                 groupAdminIdInput = ""
                            }, modifier = Modifier.weight(1f)) { Text("Appoint Admin") }
                            OutlinedButton(enabled = !busy && groupAdminIdInput.length == 7, onClick = {
                                queueGroupAction("GROUP_REMOVE_ADMIN", groupId, JSONObject().put("userId", groupAdminIdInput))
                                 groupAdminIdInput = ""
                            }, modifier = Modifier.weight(1f)) { Text("Remove Admin") }
                        }
                        HorizontalDivider()
                        Button(enabled = !busy, onClick = {
                            runAction {
                                val invite = HubApi.createGroupInvite(baseUrl, token, groupId)
                                val shareText = invite.optString("shareText")
                                if (shareText.isNotBlank()) {
                                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(shareText))
                                    Toast.makeText(context, "Seven-day invite token copied.", Toast.LENGTH_LONG).show()
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Create / Replace Invite Token") }
                        OutlinedButton(enabled = !busy, onClick = {
                            queueGroupAction("GROUP_REVOKE_INVITE", groupId, JSONObject())
                             Toast.makeText(context, "Invite revocation queued.", Toast.LENGTH_SHORT).show()
                        }, modifier = Modifier.fillMaxWidth()) { Text("Revoke Invite Link") }
                    }
                },
                confirmButton = { TextButton(onClick = { showGroupManagementDialog = false }) { Text("Done", color = AdvanceChatTheme.Gold) } },
                containerColor = AdvanceChatTheme.BackgroundBottom,
                titleContentColor = AdvanceChatTheme.Gold,
                textContentColor = AdvanceChatTheme.White
            )
        }

        if (showStatusPicker) {
            AlertDialog(
                onDismissRequest = { showStatusPicker = false },
                title = { Text("Choose status viewers", color = AdvanceChatTheme.White) },
                text = {
                    Column(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(statusViewerSearch, { statusViewerSearch = it }, modifier = Modifier.fillMaxWidth(),
                            singleLine = true, label = { Text("Search name or VIP ID", color = AdvanceChatTheme.White) })
                        LazyColumn {
                            items(statusViewerCandidates.filter { it.name.contains(statusViewerSearch, true) || it.id.contains(statusViewerSearch) }, key = { it.id }) { person ->
                                Row(Modifier.fillMaxWidth().clickable {
                                    selectedStatusContactIds = if (person.id in selectedStatusContactIds) selectedStatusContactIds - person.id else selectedStatusContactIds + person.id
                                }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = person.id in selectedStatusContactIds, onCheckedChange = { checked ->
                                        selectedStatusContactIds = if (checked) selectedStatusContactIds + person.id else selectedStatusContactIds - person.id
                                    })
                                    Column(Modifier.weight(1f)) {
                                        Text(person.name, fontWeight = FontWeight.SemiBold, color = AdvanceChatTheme.White)
                                        Text("VIP ID: ${person.id}", fontSize = 10.sp, color = AdvanceChatTheme.SecondaryText)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showStatusPicker = false; statusViewerSearch = "" }) { Text("Done (${selectedStatusContactIds.size})", color = AdvanceChatTheme.White) } },
                dismissButton = { TextButton(onClick = { showStatusPicker = false }) { Text("Close", color = AdvanceChatTheme.White) } }
            )
        }
        saveUnknownVipId?.let { vipId ->
            AlertDialog(
                onDismissRequest = { saveUnknownVipId = null; unknownContactName = "" },
                title = { Text("Save VIP Contact", color = AdvanceChatTheme.White) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("VIP ID: $vipId", color = AdvanceChatTheme.White)
                        OutlinedTextField(unknownContactName, { unknownContactName = it.take(60) },
                            label = { Text("Contact name", color = AdvanceChatTheme.White) }, singleLine = true)
                    }
                },
                confirmButton = {
                    TextButton(enabled = unknownContactName.isNotBlank() && !busy, onClick = {
                        runAction {
                            HubApi.saveContact(baseUrl, token, vipId, unknownContactName.trim())
                            contacts = (contacts + HubContact(vipId, unknownContactName.trim())).distinctBy { it.id }
                            saveHubContacts(vault, userId, contacts)
                            saveUnknownVipId = null
                            unknownContactName = ""
                        }
                    }) { Text("Save", color = AdvanceChatTheme.White) }
                },
                dismissButton = { TextButton(onClick = { saveUnknownVipId = null; unknownContactName = "" }) { Text("Cancel", color = AdvanceChatTheme.White) } }
            )
        }
        selectedStatusViewer?.let { status ->
            Dialog(onDismissRequest = { selectedStatusViewer = null }) {
                Surface(Modifier.fillMaxSize(), color = Color(0xFF07150F), shape = RoundedCornerShape(16.dp),
                    border = AdvanceChatTheme.GoldBorder) {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (status.ownerId == userId) "Your Status" else "Status • ${status.ownerId}",
                                modifier = Modifier.weight(1f), color = AdvanceChatTheme.GoldHighlight, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { selectedStatusViewer = null }) { Text("Close", color = AdvanceChatTheme.White) }
                        }
                        if (status.mediaPath != null && status.mediaMime.startsWith("image/")) {
                            AsyncImage(model = File(status.mediaPath), contentDescription = status.mediaName,
                                modifier = Modifier.fillMaxWidth().weight(1f), contentScale = ContentScale.Fit)
                        } else if (status.mediaPath != null && status.mediaMime.startsWith("video/")) {
                            HubStatusVideo(status.mediaPath, delayAutoplayForStatus = true)
                        } else Spacer(Modifier.weight(1f))
                        if (status.text.isNotBlank()) Text(status.text, color = Color.White, fontSize = 16.sp)
                        Text(status.createdAt, color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
                    }
                }
            }
        }
        if (showKeyRestoreDialog) {
            AlertDialog(
                onDismissRequest = { showKeyRestoreDialog = false; keyRestorePassword = "" },
                title = { Text("Re-sync Keys", color = AdvanceChatTheme.White) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Apne account ka password enter karein. Server se sirf encrypted key backup liya jayega; private key device par hi decrypt hogi.", color = AdvanceChatTheme.White)
                        OutlinedTextField(
                            value = keyRestorePassword,
                            onValueChange = { keyRestorePassword = it.take(128) },
                            label = { Text("Account password", color = AdvanceChatTheme.White) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                        )
                    }
                },
                confirmButton = {
                    TextButton(enabled = keyRestorePassword.isNotBlank() && !busy, onClick = {
                        val passwordChars = keyRestorePassword.toCharArray()
                        runAction {
                            try {
                                val backupResponse = HubApi.getKeyBackup(baseUrl, token)
                                val backup = backupResponse.optJSONObject("backup")
                                    ?: throw IllegalStateException("Is account ke liye encrypted key backup available nahi hai.")
                                val registeredPublicKey = HubApi.publicKey(baseUrl, token, userId)
                                require(backup.optString("publicKey") == registeredPublicKey) {
                                    "Server key aur backup key match nahi karte. Restore rok diya gaya."
                                }
                                MessageCrypto.restorePasswordEncryptedBackup(vault, userId, passwordChars, backup)
                                showKeyRestoreDialog = false
                                refresh++
                            } finally {
                                passwordChars.fill('\u0000')
                                keyRestorePassword = ""
                            }
                        }
                    }) { Text("Restore key", color = AdvanceChatTheme.White) }
                },
                dismissButton = {
                    TextButton(onClick = { showKeyRestoreDialog = false; keyRestorePassword = "" }) { Text("Cancel", color = AdvanceChatTheme.White) }
                }
            )
        }
        if (issueTarget != null) {
            AlertDialog(
                onDismissRequest = { issueTarget = null; issueText = "" },
                title = { Text("Report App Issue", color = AdvanceChatTheme.White) },
                text = { OutlinedTextField(issueText, { issueText = it.take(4000) }, label = { Text("Describe the issue", color = AdvanceChatTheme.White) }, minLines = 3) },
                confirmButton = {
                    TextButton(enabled = issueText.isNotBlank() && !busy, onClick = {
                        runAction {
                            HubApi.sendAppIssue(baseUrl, token, "Message ${issueTarget}: $issueText")
                            issueTarget = null
                            issueText = ""
                        }
                    }) { Text("Submit", color = AdvanceChatTheme.White) }
                },
                dismissButton = { TextButton(onClick = { issueTarget = null }) { Text("Cancel", color = AdvanceChatTheme.White) } }
            )
        }
        if (selectedChat != null && vault.has("hub_chat_lock_pin_" + selectedChat!!.id) && unlockedChatId != selectedChat!!.id) {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("Chat locked", color = AdvanceChatTheme.White) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Is chat ko kholne ke liye apna local PIN enter karein.", color = AdvanceChatTheme.White)
                        OutlinedTextField(chatUnlockInput, { chatUnlockInput = it.filter(Char::isDigit).take(8) },
                            label = { Text("Chat PIN", color = AdvanceChatTheme.White) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        val expected = vault.get("hub_chat_lock_pin_" + selectedChat!!.id).orEmpty()
                        if (chatUnlockInput == expected) {
                            unlockedChatId = selectedChat!!.id
                            chatUnlockInput = ""
                        } else {
                            chatUnlockInput = ""
                            error = "Chat PIN incorrect."
                        }
                    }, enabled = chatUnlockInput.length in 4..8) { Text("Unlock chat", color = AdvanceChatTheme.White) }
                }
            )
        }
        if (reactionTarget != null) {
            AlertDialog(
                onDismissRequest = { reactionTarget = null; reactionComment = "" },
                title = { Text("Comment on message", color = AdvanceChatTheme.White) },
                text = { OutlinedTextField(reactionComment, { reactionComment = it.take(800) }, label = { Text("Comment", color = AdvanceChatTheme.White) }) },
                confirmButton = {
                    TextButton(onClick = {
                        val id = reactionTarget!!
                        runAction {
                            val chat = selectedChat ?: throw IllegalStateException("Open a conversation first.")
                            val keys = getRecipientKeys(chat.members)
                            val encryptedComment = withContext(Dispatchers.Default) { MessageCrypto.encryptText(reactionComment, keys) }
                            HubApi.react(baseUrl, token, id, "comment", encryptedComment)
                            reactionTarget = null
                            reactionComment = ""
                        }
                    }, enabled = reactionComment.isNotBlank()) { Text("Send comment", color = AdvanceChatTheme.White) }
                },
                dismissButton = { TextButton(onClick = { reactionTarget = null }) { Text("Cancel", color = AdvanceChatTheme.White) } }
            )
        }

    }

    if (showHubHistory) {
        AlertDialog(
            onDismissRequest = { showHubHistory = false; activeBottomTab = "Chat" },
            title = { Text("Chat History", color = AdvanceChatTheme.Gold, fontWeight = FontWeight.Bold) },
            text = {
                if (hubHistoryRows.isEmpty()) {
                    Text("Abhi local history mein koi saved message nahi hai.", color = AdvanceChatTheme.SecondaryText)
                } else {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(hubHistoryRows, key = { it.id }) { row ->
                            Surface(
                                color = AdvanceChatTheme.Card,
                                shape = RoundedCornerShape(10.dp),
                                border = AdvanceChatTheme.GoldBorder
                            ) {
                                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(row.role.replace('_', ' ').uppercase(), color = AdvanceChatTheme.Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    Text(row.text, color = AdvanceChatTheme.White, fontSize = 12.sp, maxLines = 4)
                                    Text(java.text.DateFormat.getDateTimeInstance().format(Date(row.createdAt)),
                                        color = AdvanceChatTheme.SecondaryText, fontSize = 9.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHubHistory = false; activeBottomTab = "Chat" }) {
                    Text("Close", color = AdvanceChatTheme.Gold)
                }
            },
            containerColor = AdvanceChatTheme.BackgroundBottom,
            titleContentColor = AdvanceChatTheme.Gold,
            textContentColor = AdvanceChatTheme.White
        )
    }

    if (showMessageTranslationLanguages) {
        AlertDialog(
            onDismissRequest = {
                showMessageTranslationLanguages = false
                translationTargetMessageId = null
            },
            title = {
                Text("Translate message", color = AdvanceChatTheme.Gold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 340.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Select target language:", color = AdvanceChatTheme.White)
                    listOf("English", "Roman Urdu", "Urdu", "Hindi", "Spanish", "French", "Arabic")
                        .forEach { language ->
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    val selectedMessage = messages.firstOrNull {
                                        it.id == translationTargetMessageId
                                    }
                                    showMessageTranslationLanguages = false
                                    translationTargetMessageId = null
                                    if (selectedMessage == null) {
                                        error = "Selected message ab chat mein available nahi."
                                    } else if (busy) {
                                        error = "Pehle current operation complete hone dein."
                                    } else {
                                        runAction {
                                            withContext(Dispatchers.Main.immediate) {
                                                translatingMessageId = selectedMessage.id
                                                translatedMessages = translatedMessages - selectedMessage.id
                                                translationErrors = translationErrors - selectedMessage.id
                                            }
                                            try {
                                                val translatedText = InternetAssistant.translate(
                                                    selectedMessage.text,
                                                    language
                                                )
                                                withContext(Dispatchers.Main.immediate) {
                                                    translatedMessages = translatedMessages + (
                                                        selectedMessage.id to Triple(
                                                            language,
                                                            selectedMessage.text,
                                                            translatedText
                                                        )
                                                    )
                                                }
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (translationFailure: Exception) {
                                                withContext(Dispatchers.Main.immediate) {
                                                    val reason = translationFailure.message
                                                        ?.take(180)
                                                        ?.ifBlank { "Network ya translation provider error." }
                                                        ?: "Network ya translation provider error."
                                                    translationErrors = translationErrors + (
                                                        selectedMessage.id to reason
                                                    )
                                                    error = "Message translate nahi hua: $reason"
                                                }
                                            } finally {
                                                withContext(Dispatchers.Main.immediate) {
                                                    if (translatingMessageId == selectedMessage.id) {
                                                        translatingMessageId = null
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(language, color = AdvanceChatTheme.White)
                            }
                        }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMessageTranslationLanguages = false
                        translationTargetMessageId = null
                    }
                ) {
                    Text("Cancel", color = AdvanceChatTheme.Gold)
                }
            },
            containerColor = AdvanceChatTheme.BackgroundBottom,
            titleContentColor = AdvanceChatTheme.Gold,
            textContentColor = AdvanceChatTheme.White
        )
    }

    if (linkGuardPendingText.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { linkGuardPendingText = "" },
            title = { Text("Suspicious link warning") },
            text = { Text("Is message mein suspicious link indicators mile hain. Link ka destination verify karein. Agar aap phir bhi bhejna chahte hain to risk signal metadata (URL/message nahi) safety system ko report hoga. Repeated signals par 24-hour messaging restriction lag sakti hai.") },
            confirmButton = {
                TextButton(onClick = {
                    linkGuardConfirmedText = linkGuardPendingText
                    messageText = linkGuardPendingText
                    linkGuardPendingText = ""
                    sendChatMessage()
                }) { Text("I checked — send") }
            },
            dismissButton = { TextButton(onClick = { linkGuardPendingText = "" }) { Text("Cancel") } }
        )
    }

    if (error.isNotBlank()) {
        LaunchedEffect(error) {
            Toast.makeText(context, error, Toast.LENGTH_LONG).show()
        }
    }
}

private fun parseAttachmentText(text: String): JSONObject? {
    if (!text.startsWith("@@SHAHZAD_FILE@@")) return null
    return runCatching { JSONObject(text.removePrefix("@@SHAHZAD_FILE@@")) }.getOrNull()
}

private fun displayFileName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: (uri.lastPathSegment ?: "attachment.bin")
}


@Composable
private fun AdvanceChatWelcomeScreen(onContinue: () -> Unit) {
    val features = listOf(
        Triple("📌", "Pin Chat", "Important chats ko list mein upar rakhein."),
        Triple("🔕", "Mute", "Chat notifications ko waqt ke liye mute karein."),
        Triple("⏳", "Disappearing Messages", "Supported chat expiry options."),
        Triple("🔒", "Chat Lock", "Individual chat ko local PIN se lock karein."),
        Triple("🛡️", "Block / Report", "Contacts ko block ya report karein."),
        Triple("✨", "Gemini AI Tools", "Chat summary aur smart reply tools."),
        Triple("🌐", "Translation", "Messages ko supported languages mein translate karein."),
        Triple("🎨", "Wallpapers", "Chat appearance aur wallpaper customize karein."),
        Triple("🖼️", "Custom Chat Icon", "Conversation ka icon customize karein.")
    )
    val accents = listOf(AdvanceChatTheme.Card)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("CHAT & COMMUNITY", color = AdvanceChatTheme.Gold, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Text("20 VIP features • private conversations • connected workspace",
            color = AdvanceChatTheme.SecondaryText, fontSize = 12.sp)
        features.take(9).chunked(3).forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEachIndexed { columnIndex, item ->
                    val accent = accents[0]
                    Surface(
                        modifier = Modifier.weight(1f).aspectRatio(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0B2118),
                        border = AdvanceChatTheme.GoldBorder
                    ) {
                        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(40.dp).shadow(8.dp, RoundedCornerShape(12.dp), ambientColor = AdvanceChatTheme.Gold, spotColor = AdvanceChatTheme.Gold).background(Brush.linearGradient(listOf(Color(0xFFF3D574), Color(0xFFD4AF37), Color(0xFFA67C1E))), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Text(item.first, fontSize = 21.sp, color = Color(0xFF081B12)) }
                            Text(item.second, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                color = AdvanceChatTheme.White)
                            Text(item.third, fontSize = 10.sp,
                                color = AdvanceChatTheme.SecondaryText)
                        }
                    }
                }
                if (row.size < 3) repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        OutlinedButton(onClick = onContinue, enabled = true, modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp), border = AdvanceChatTheme.GoldBorder,
            colors = ButtonDefaults.outlinedButtonColors(containerColor = AdvanceChatTheme.Card, contentColor = AdvanceChatTheme.GoldHighlight)) {
            Text("Continue", fontWeight = FontWeight.Black, fontSize = 16.sp, color = AdvanceChatTheme.White)
        }
        Text("AI actions require a configured Gemini API key. Online chat requires an active account and server connection.",
            color = AdvanceChatTheme.SecondaryText, fontSize = 10.sp)
    }
}

@Composable
private fun HubInfoCard(title: String, detail: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = AdvanceChatTheme.Card),
        border = AdvanceChatTheme.GoldBorder
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, color = Color(0xFFFFD58A), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(detail, color = AdvanceChatTheme.SecondaryText, fontSize = 12.sp)
        }
    }
}
