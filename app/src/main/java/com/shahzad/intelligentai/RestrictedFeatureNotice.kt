package com.shahzad.intelligentai

import androidx.compose.animation.core.animateFloat
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MarineGold = Color(0xFFFFD58A)
private val MarineTeal = Color(0xFF6DE7D9)

@Composable
fun RestrictedFeatureNotice(feature: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xCC0A303B)),
            border = BorderStroke(1.dp, Color(0xFF56CFC7))
        ) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = MarineGold, modifier = Modifier.size(42.dp))
                Text("Administrator access only", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("$feature is available to the administrator only. Your account and current session are safe.",
                    color = Color(0xFFBCE8E4), fontSize = 13.sp)
            }
        }
    }
}

/** Every AI answer can receive one of four distinct feedback actions. */
@Composable
fun ChatFeedbackCard(
    vault: SecureVault,
    userId: String,
    assistantAnswer: String,
    baseUrl: String,
    accessToken: String?
) {
    var selected by remember(assistantAnswer) { mutableStateOf("") }
    var comment by remember(assistantAnswer) { mutableStateOf("") }
    var sending by remember(assistantAnswer) { mutableStateOf(false) }
    var result by remember(assistantAnswer) { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xAA0B3440)),
        border = BorderStroke(1.dp, Color(0x446BD9D0))
    ) {
        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("Answer feedback", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                FeedbackChoice("Thumbs Up", selected == "thumbs_up", { selected = "thumbs_up"; result = "" }) {
                    Icon(Icons.Default.ThumbUp, null, modifier = Modifier.size(17.dp))
                }
                FeedbackChoice("Thumbs Down", selected == "thumbs_down", { selected = "thumbs_down"; result = "" }) {
                    Icon(Icons.Default.ThumbDown, null, modifier = Modifier.size(17.dp))
                }
                FeedbackChoice("Comment", selected == "comment", { selected = "comment"; result = "" }) {
                    Icon(Icons.Default.Chat, null, modifier = Modifier.size(17.dp))
                }
                FeedbackChoice("Reflect / App Status", selected == "reflect_status", { selected = "reflect_status"; result = "" }) {
                    Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(17.dp))
                }
            }
            if (selected == "comment") {
                OutlinedTextField(
                    value = comment, onValueChange = { comment = it.take(1000); result = "" },
                    modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 3,
                    label = { Text("Comment or bug report") }
                )
            }
            Button(
                enabled = selected.isNotBlank() && !sending && (selected != "comment" || comment.isNotBlank()),
                onClick = {
                    sending = true
                    val category = selected
                    val message = when (category) {
                        "thumbs_up" -> "User marked an AI response as helpful."
                        "thumbs_down" -> "User marked an AI response as not helpful."
                        "comment" -> comment
                        // Do not copy the private answer into the plaintext feedback table.
                        // The actual reflection is published separately as an encrypted Only You status.
                        else -> "User requested a private reflection/app-status update."
                    }
                    FeedbackStore.add(vault, userId, category, message)
                    AdminAuditStore.log(vault, userId, "answer_feedback", query = message)
                    scope.launch {
                        var central = false
                        try {
                            if (!baseUrl.isBlank() && !accessToken.isNullOrBlank()) {
                                HubApi.sendFeedback(baseUrl, accessToken, category, message)
                                central = true
                            }
                            if (category == "reflect_status" && !baseUrl.isBlank() && !accessToken.isNullOrBlank()) {
                                val key = MessageCrypto.publicKey(vault, userId)
                                val envelope = MessageCrypto.encryptText(assistantAnswer.take(1500), mapOf(userId to key))
                                HubApi.publishStatus(baseUrl, accessToken, envelope, "PRIVATE", emptyList())
                            }
                            result = when {
                                central -> if (category == "reflect_status") "Local aur central feedback save; private encrypted status publish hua."
                                    else "Feedback local aur central admin panel mein save ho gaya."
                                else -> "Feedback local encrypted storage mein save hua. Central sync ke liye online server login zaroori hai."
                            }
                            comment = ""
                            selected = ""
                        } catch (e: Exception) {
                            result = "Local feedback save hua; central sync fail: ${e.message ?: "connection error"}"
                        } finally { sending = false }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (sending) "Sending..." else "Submit feedback") }
            if (result.isNotBlank()) Text(result, color = MarineTeal, fontSize = 10.sp)
        }
    }
}

@Composable
private fun FeedbackChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CompositionLocalProvider(LocalContentColor provides if (selected) MarineTeal else MaterialTheme.colorScheme.onSurface) { icon() }
            Text(label, fontSize = 8.sp, maxLines = 1, color = if (selected) MarineTeal else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The guide disappears only after the HTTPS server and Google Drive are both verified live. */
@Composable
fun AdminBackendSettingsCard(
    vault: SecureVault,
    adminToken: String,
    initialEndpoint: String = vault.backendBaseUrl(),
    onEndpointSaved: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var endpoint by remember { mutableStateOf(initialEndpoint) }
    var savedEndpoint by remember { mutableStateOf(initialEndpoint) }
    var serverConnected by remember { mutableStateOf(false) }
    var driveConnected by remember { mutableStateOf(false) }
    var oauthConfigured by remember { mutableStateOf(false) }
    var connectedAt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(savedEndpoint, adminToken, refresh) {
        serverConnected = false
        driveConnected = false
        oauthConfigured = false
        connectedAt = ""
        if (savedEndpoint.isBlank()) return@LaunchedEffect
        runCatching {
            HubApi.health(savedEndpoint)
            serverConnected = true
            if (adminToken.isNotBlank()) {
                val status = HubApi.adminDriveStatus(savedEndpoint, adminToken)
                driveConnected = status.optBoolean("connected")
                oauthConfigured = status.optBoolean("oauthConfigured")
                connectedAt = status.optString("connectedAt")
            }
        }.onFailure { error = it.message ?: "Connection check fail ho gaya." }
    }

    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Cloud, contentDescription = null, tint = MarineGold)
                Spacer(Modifier.width(8.dp))
                Text("Admin Panel • Live Connections", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            OutlinedTextField(
                value = endpoint, onValueChange = {
                    endpoint = it.trim()
                    if (endpoint.trimEnd('/') != savedEndpoint.trimEnd('/')) {
                        serverConnected = false
                        driveConnected = false
                    }
                    error = ""
                },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("HTTP Server URL (HTTPS required)") },
                placeholder = { Text("https://shahzad-labs-phase2-preview.myrules3377.workers.dev") }
            )
            Button(onClick = {
                runCatching {
                    val uri = java.net.URI(endpoint.trim().trimEnd('/'))
                    require(uri.scheme.equals("https", true) &&
                        uri.host?.equals("shahzad-labs-phase2-preview.myrules3377.workers.dev", true) == true &&
                        (uri.port == -1 || uri.port == 443) &&
                        (uri.path.isNullOrBlank() || uri.path == "/") &&
                        uri.userInfo == null && uri.query == null && uri.fragment == null) {
                        "Is Preview build mein sirf official Preview Worker URL allowed hai. Admin token kisi custom host ko nahi bheja jayega."
                    }
                    endpoint = PREVIEW_BACKEND_URL
                    savedEndpoint = PREVIEW_BACKEND_URL
                    vault.put("hub_backend_url", PREVIEW_BACKEND_URL)
                    onEndpointSaved(PREVIEW_BACKEND_URL)
                    refresh++
                    error = ""
                }.onFailure { error = it.message ?: "Server URL invalid hai." }
            }, modifier = Modifier.fillMaxWidth()) { Text("Save & verify server URL") }
            ConnectionLine("Backend Server", serverConnected, if (endpoint.isBlank()) "URL not set" else if (serverConnected) "HTTPS health check successful" else "Not connected")
            Text("Google Drive Connection", color = MarineGold, fontWeight = FontWeight.Bold)
            ConnectionLine("Google Drive", driveConnected, if (driveConnected) "Connected • OAuth verified" else "Not connected")
            if (driveConnected && connectedAt.isNotBlank()) Text("Connected at: $connectedAt", fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                enabled = serverConnected && adminToken.isNotBlank() && !busy && !driveConnected,
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val authorizationUrl = HubApi.adminDriveConnect(endpoint, adminToken)
                            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(authorizationUrl)))
                            error = "Google consent page open ho gaya. Permission approve karke app mein wapas aayein, phir Refresh dabayein."
                        } catch (e: Exception) { error = e.message ?: "Google Drive connect start nahi hua." }
                        finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Opening Google..." else if (driveConnected) "Google Drive Connected" else "Connect Google Drive") }
            OutlinedButton(
                enabled = serverConnected && adminToken.isNotBlank() && !busy,
                onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()
            ) { Text("Refresh connection status") }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)

            if (!(serverConnected && driveConnected)) {
                HorizontalDivider()
                Text("Connection guide", color = MarineGold, fontWeight = FontWeight.Bold)
                Text(
                    "1. Render par backend project deploy karein.\n" +
                    "2. Render Secrets mein DATABASE_URL, JWT_SECRET, ADMIN_SETUP_TOKEN aur DRIVE_TOKEN_ENCRYPTION_KEY add karein.\n" +
                    "3. Google Cloud mein Google Drive API enable karke OAuth Web Client banayein.\n" +
                    "4. GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET aur GOOGLE_REDIRECT_URI Render Secrets mein set karein.\n" +
                    "5. GOOGLE_REDIRECT_URI ka end /v1/drive/oauth/callback ho.\n" +
                    "6. Yahan Render ka HTTPS URL save karein, phir Connect Google Drive dabayein.\n" +
                    "7. Google consent approve karne ke baad Refresh connection status dabayein.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp
                )
                Text(
                    if (!serverConnected) "Pehle server ko live aur HTTPS par verify karein."
                    else if (!oauthConfigured) "Google OAuth credentials abhi Render Environment mein configured nahi."
                    else "Server live hai. Google Drive authorization complete karna baqi hai.",
                    color = MarineTeal, fontSize = 10.sp
                )
            } else {
                Surface(
                    color = Color(0x2234C88A),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0x6655D7A4))
                ) {
                    Text("✅ Server aur Google Drive dono live verify ho gaye. Setup guide hide kar di gayi hai.",
                        Modifier.padding(12.dp), color = MarineTeal, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    MarineCompletionRain(Modifier.fillMaxWidth().height(26.dp))
                }
            }
        }
    }
}

@Composable
private fun ConnectionLine(title: String, connected: Boolean, detail: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(if (connected) "OK" else "Not Set", color = if (connected) MarineTeal else MaterialTheme.colorScheme.error,
            fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
    Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
}

@Composable
fun MarineCompletionRain(modifier: Modifier = Modifier) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "completion-rain")
    val fall by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.LinearEasing)
        ), label = "rain-fall"
    )
    androidx.compose.foundation.Canvas(modifier) {
        repeat(24) { i ->
            val x = size.width * ((i * 0.137f) % 1f)
            val y = size.height * ((fall + i * 0.071f) % 1f)
            drawLine(Color(0xFF8EF5E6).copy(alpha = 0.65f), androidx.compose.ui.geometry.Offset(x,y),
                androidx.compose.ui.geometry.Offset(x - 2f,y + 8f), strokeWidth = 1.5f)
        }
    }
}

/** Central monitoring is shown beside device-local records, with honest sync status. */
@Composable
fun AdminMonitoringCard(vault: SecureVault, baseUrl: String, adminToken: String) {
    var refresh by remember { mutableIntStateOf(0) }
    var remote by remember { mutableStateOf<JSONObject?>(null) }
    var syncError by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val events = remember(refresh) {
        (LocalAuthStore.accountIds(vault) + "admin")
            .distinct().flatMap { AdminAuditStore.list(vault, it) }
            .sortedByDescending { it.timestamp }.take(100)
    }
    val feedback = remember(refresh) { FeedbackStore.list(vault).take(100) }
    val formatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT) }

    LaunchedEffect(refresh, baseUrl, adminToken) {
        if (baseUrl.isNotBlank() && adminToken.isNotBlank()) {
            loading = true
            runCatching { HubApi.adminMonitoring(baseUrl, adminToken) }
                .onSuccess { remote = it; syncError = "" }
                .onFailure { remote = null; syncError = it.message ?: "Central panel sync unavailable." }
            loading = false
        }
    }

    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Admin Monitoring & Feedback", modifier = Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { refresh++ }) { Text("Refresh") }
            }
            Text("Local: ${events.size} audit records • ${feedback.size} feedback",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            val audits = remote?.optJSONArray("audits") ?: JSONArray()
            val centralFeedback = remote?.optJSONArray("feedback") ?: JSONArray()
            Text(
                if (remote != null) "Central backend: ${audits.length()} audits • ${centralFeedback.length()} feedback • ${remote?.optInt("totalUsers", 0)} users"
                else "Central backend: Not connected",
                color = if (remote != null) MarineTeal else MaterialTheme.colorScheme.error, fontSize = 11.sp)
            if (syncError.isNotBlank()) Text(syncError, color = MaterialTheme.colorScheme.error, fontSize = 10.sp)

            Text("Central audit feed", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            for (i in 0 until minOf(30, audits.length())) {
                val item = audits.optJSONObject(i) ?: continue
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${item.optString("type")} • ${item.optString("toolId")}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("User: ${item.optString("userId")} • ${item.optString("timestamp")}", fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (item.optString("query").isNotBlank()) Text(item.optString("query"), fontSize = 11.sp)
                }
                HorizontalDivider()
            }
            Text("Central feedback inbox", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            for (i in 0 until minOf(30, centralFeedback.length())) {
                val item = centralFeedback.optJSONObject(i) ?: continue
                Text("${item.optString("category")} • ${item.optString("userId")}: ${item.optString("message")}",
                    fontSize = 11.sp)
            }
            Text("Device-local queue: ${feedback.size} feedback entries", fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Central data refresh needs a live Render backend and a valid admin session token.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
