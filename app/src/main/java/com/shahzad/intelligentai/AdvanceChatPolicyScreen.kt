package com.shahzad.intelligentai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private data class PublishedPolicyPage(val title: String, val content: String)

@Composable
internal fun PolicyConsentScreen(
    baseUrl: String,
    token: String,
    onBack: () -> Unit,
    onAgree: (Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    var pages by remember { mutableStateOf<List<PublishedPolicyPage>>(emptyList()) }
    var version by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Loading the latest published policy…") }

    suspend fun loadPolicy() {
        loading = true
        error = ""
        checked = false
        runCatching { HubApi.publicPolicy(baseUrl, token) }
            .onSuccess { response ->
                version = response.optInt("version", 0)
                val rows = response.optJSONArray("pages")
                pages = if (rows == null) emptyList() else (0 until rows.length()).mapNotNull { index ->
                    rows.optJSONObject(index)?.let {
                        PublishedPolicyPage(it.optString("title"), it.optString("content"))
                    }
                }.filter { it.title.isNotBlank() && it.content.isNotBlank() }
                status = if (version > 0 && pages.isNotEmpty()) {
                    "Please read the complete policy below. Your confirmation will be saved against version $version."
                } else {
                    "The administrator has not published a policy yet. You cannot continue until one is published."
                }
            }
            .onFailure {
                error = it.message ?: "Policy could not be loaded."
                status = "Policy unavailable. Check your connection and retry."
            }
        loading = false
    }

    LaunchedEffect(baseUrl, token) { loadPolicy() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("Back") }
                Spacer(Modifier.weight(1f))
                Text("POLICY & CONSENT", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Text("Read the administrator's current policy", fontWeight = FontWeight.Bold, fontSize = 21.sp)
            Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (error.isNotBlank()) {
                Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                OutlinedButton(onClick = { scope.launch { loadPolicy() } }, enabled = !loading) {
                    Text("Retry loading policy")
                }
            }
            if (!loading && pages.isNotEmpty()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    pages.forEachIndexed { index, page ->
                        Card(shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("${index + 1}. ${page.title}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(page.content, fontSize = 12.sp, lineHeight = 19.sp)
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = checked, onCheckedChange = { checked = it })
                    Text(
                        "I have read and understood the complete policy shown above, and I agree to the current version.",
                        fontSize = 11.sp
                    )
                }
                Button(
                    onClick = {
                        scope.launch {
                            saving = true
                            runCatching { HubApi.acceptPublicPolicy(baseUrl, token, version) }
                                .onSuccess { response ->
                                    if (response.optBoolean("accepted", false)) onAgree(version)
                                    else error = "Policy acceptance was not confirmed by the server."
                                }
                                .onFailure {
                                    error = it.message ?: "Policy acceptance failed."
                                    if (error.contains("409") || error.contains("changed", true)) loadPolicy()
                                }
                            saving = false
                        }
                    },
                    enabled = !loading && !saving && checked && version > 0 && pages.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (saving) "Submitting…" else "Confirm & Continue") }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            saving = true
                            runCatching { HubApi.rejectPublicPolicy(baseUrl, token, version) }
                                .onSuccess { response ->
                                    if (response.optBoolean("rejected", false) && response.optBoolean("signOutRequired", false)) onBack()
                                    else error = "Policy rejection was not confirmed by the server."
                                }
                                .onFailure { error = it.message ?: "Policy rejection failed." }
                            saving = false
                        }
                    },
                    enabled = !loading && !saving && version > 0 && pages.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (saving) "Submitting…" else "Reject & Sign Out") }
            } else if (!loading && pages.isEmpty()) {
                Spacer(Modifier.weight(1f))
                Text("Please contact the administrator. No policy text is available to review yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
            }
            if (error.isNotBlank() && pages.isNotEmpty()) {
                Text(error, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
            }
        }
    }
}
