package com.shahzad.intelligentai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
                Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFFD58A), modifier = Modifier.size(42.dp))
                Text("Administrator access only", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("$feature is available to the administrator only. Your account and current session are safe.",
                    color = Color(0xFFBCE8E4), fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun ChatFeedbackCard(vault: SecureVault, userId: String) {
    var rating by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xAA0B3440)),
        border = BorderStroke(1.dp, Color(0x446BD9D0))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Was this answer helpful?", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { rating = "thumbs_up"; saved = false }) {
                    Icon(Icons.Default.ThumbUp, contentDescription = "Helpful", tint = if (rating == "thumbs_up") Color(0xFF7CF0C4) else Color.LightGray)
                }
                IconButton(onClick = { rating = "thumbs_down"; saved = false }) {
                    Icon(Icons.Default.ThumbDown, contentDescription = "Not helpful", tint = if (rating == "thumbs_down") Color(0xFFFFA6A6) else Color.LightGray)
                }
                Text(if (saved) "Feedback saved on this device." else "Optional comment", color = Color(0xFFBCE8E4), fontSize = 11.sp)
            }
            OutlinedTextField(
                value = comment, onValueChange = { comment = it.take(1000); saved = false },
                modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 3,
                label = { Text("Comment or bug report") }
            )
            Button(
                enabled = rating.isNotBlank() || comment.isNotBlank(),
                onClick = {
                    FeedbackStore.add(vault, userId, rating.ifBlank { "comment" }, comment.ifBlank { "User submitted answer feedback." })
                    AdminAuditStore.log(vault, userId, "feedback_submitted", query = comment.ifBlank { rating })
                    comment = ""
                    saved = true
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Send feedback") }
            Text("Saved with your user ID and timestamp in the local admin queue. Remote delivery needs a configured backend.",
                color = Color(0xFFBCE8E4), fontSize = 10.sp)
        }
    }
}

@Composable
fun AdminMonitoringCard(vault: SecureVault) {
    var refresh by remember { mutableIntStateOf(0) }
    val events = remember(refresh) {
        (LocalAuthStore.accountIds(vault) + "admin")
            .distinct()
            .flatMap { AdminAuditStore.list(vault, it) }
            .sortedByDescending { it.timestamp }
            .take(100)
    }
    val feedback = remember(refresh) { FeedbackStore.list(vault).take(100) }
    val formatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT) }
    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Admin Monitoring & Feedback", modifier = Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { refresh++ }) { Text("Refresh") }
            }
            Text("Local audit records: ${events.size}  •  Feedback entries: ${feedback.size}",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            if (events.isEmpty()) Text("Abhi koi tool activity record nahi hui.", fontSize = 12.sp)
            events.take(25).forEach { event ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${event.type} • ${event.toolId}", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Text("User ID: ${event.userId} • ${formatter.format(Date(event.timestamp))}", fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (event.query.isNotBlank()) Text(event.query, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
            Text("Feedback inbox", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            if (feedback.isEmpty()) Text("Abhi feedback inbox khali hai.", fontSize = 12.sp)
            feedback.take(20).forEach { entry ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${entry.category} • User ID: ${entry.userId}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(formatter.format(Date(entry.timestamp)), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(entry.message, fontSize = 11.sp)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
            Text("These records are local to this device. Multi-device central analytics and direct admin delivery require the backend API.",
                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}


@Composable
fun AdminBackendSettingsCard(vault: SecureVault) {
    var endpoint by remember { mutableStateOf(vault.get("hub_backend_url").orEmpty()) }
    var status by remember { mutableStateOf(if (endpoint.isBlank()) "Not Set" else "Active • saved locally; health not verified") }
    var error by remember { mutableStateOf("") }
    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Encrypted Hub Backend", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("HTTPS API base URL. Server authentication, message storage, media upload, access control and key exchange must be implemented on the server.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(endpoint, { endpoint = it.trim(); error = "" },
                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("https://your-server.example") })
            Text(status, color = if (status.startsWith("Active")) Color(0xFF2EAA7C) else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Button(onClick = {
                runCatching {
                    val uri = java.net.URI(endpoint.trim().trimEnd('/'))
                    require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
                        uri.userInfo == null && uri.query == null && uri.fragment == null) {
                        "Valid HTTPS base URL enter karein. URL mein password, query ya fragment na ho."
                    }
                    endpoint = uri.toString().trimEnd('/')
                    vault.put("hub_backend_url", endpoint)
                    status = "Active • URL saved locally; server health not verified"
                    error = ""
                }.onFailure {
                    status = "Error"
                    error = it.message ?: "Backend URL invalid hai."
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Save backend URL") }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
            Text("Admin unlock is verified against POST /v1/admin/unlock. The master code is not stored in this app.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
        }
    }
}
