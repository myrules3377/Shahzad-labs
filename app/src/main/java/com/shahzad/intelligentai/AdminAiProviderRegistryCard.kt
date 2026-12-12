package com.shahzad.intelligentai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

private fun defaultProviderEndpoint(protocol: String): String = when (protocol) {
    "GEMINI" -> "https://generativelanguage.googleapis.com/v1beta"
    "GROQ" -> "https://api.groq.com/openai/v1"
    "OPENAI_COMPATIBLE" -> "https://api.openai.com/v1"
    else -> ""
}

private fun generatedProviderId(displayName: String, providers: List<JSONObject>): String {
    val normalizedBase = displayName.lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .take(54)
        .ifBlank { "provider" }
    val base = if (normalizedBase.length < 2) "provider-$normalizedBase" else normalizedBase
    val used = providers.map { it.optString("providerId") }.toSet()
    if (base !in used) return base
    var suffix = 2
    while (true) {
        val tail = "-$suffix"
        val candidate = base.take(63 - tail.length) + tail
        if (candidate !in used) return candidate
        suffix++
    }
}

private fun providerTypeLabel(protocol: String): String = when (protocol) {
    "GEMINI" -> "Google Gemini"
    "GROQ" -> "Groq"
    "OPENAI_COMPATIBLE" -> "OpenAI-compatible"
    else -> "Custom HTTPS provider"
}

@Composable
internal fun AdminAiProviderRegistryCard(
    backendUrl: String,
    adminToken: String
) {
    val scope = rememberCoroutineScope()
    var providers by remember { mutableStateOf(emptyList<JSONObject>()) }
    var displayName by remember { mutableStateOf("") }
    var modelName by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var providerId by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf("GEMINI") }
    var endpointUrl by remember { mutableStateOf("") }
    var requestCapacity by remember { mutableStateOf("1000") }
    var tokenCapacity by remember { mutableStateOf("1000000") }
    var priority by remember { mutableStateOf("100") }
    var enabled by remember { mutableStateOf(false) }
    var advancedOpen by remember { mutableStateOf(false) }
    var typeMenuOpen by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var testingId by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<JSONObject?>(null) }

    suspend fun reloadProviders() {
        if (backendUrl.isBlank() || adminToken.isBlank()) return
        val result = HubApi.adminAiProviderRegistry(backendUrl, adminToken)
        providers = (0 until result.length()).mapNotNull { index ->
            result.optJSONObject(index)?.let { JSONObject(it.toString()) }
        }
    }

    fun clearEditor() {
        displayName = ""
        modelName = ""
        apiKey = ""
        providerId = ""
        protocol = "GEMINI"
        endpointUrl = ""
        requestCapacity = "1000"
        tokenCapacity = "1000000"
        priority = "100"
        enabled = false
        advancedOpen = false
    }

    LaunchedEffect(backendUrl, adminToken) {
        if (backendUrl.isBlank() || adminToken.isBlank()) {
            message = "Admin session aur Worker URL required hain."
        } else {
            loading = true
            runCatching { reloadProviders() }
                .onSuccess { message = "" }
                .onFailure { message = it.message?.take(180) ?: "Provider list load nahi ho saki." }
            loading = false
        }
    }

    Card(shape = RoundedCornerShape(18.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("AI Provider Registry", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(
                "Simple setup: provider name, model name aur API key. Provider ID aur standard endpoint automatically set hote hain.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )
            if (backendUrl.isBlank() || adminToken.isBlank()) {
                Text("Admin login aur valid HTTP Server URL set karne ke baad provider management available hogi.",
                    color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            } else {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it.take(80) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Provider Name") }
                )
                Box {
                    OutlinedButton(onClick = { typeMenuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Provider: ${providerTypeLabel(protocol)}")
                    }
                    DropdownMenu(expanded = typeMenuOpen, onDismissRequest = { typeMenuOpen = false }) {
                        listOf(
                            "GEMINI" to "Google Gemini",
                            "GROQ" to "Groq",
                            "OPENAI_COMPATIBLE" to "OpenAI-compatible",
                            "CUSTOM" to "Custom HTTPS provider"
                        ).forEach { (value, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    protocol = value
                                    endpointUrl = defaultProviderEndpoint(value)
                                    typeMenuOpen = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it.take(160) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Model Name") },
                    placeholder = { Text("e.g. gemini-3.5-flash-lite") }
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(if (providerId.isBlank()) "API Key" else "New API Key (blank keeps saved key)") },
                    visualTransformation = PasswordVisualTransformation()
                )
                Text(
                    if (providerId.isBlank()) "Provider ID: Auto-generated after saving"
                    else "Provider ID: $providerId",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { advancedOpen = !advancedOpen }) {
                    Text(if (advancedOpen) "Hide advanced settings" else "Advanced settings")
                }
                if (advancedOpen) {
                    OutlinedTextField(
                        value = endpointUrl,
                        onValueChange = { endpointUrl = it.take(300) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("HTTPS Endpoint URL") },
                        placeholder = { Text("Only required for custom providers") }
                    )
                    Text(
                        "HTTP Server URL Worker setting alag hai. Yahan sirf provider API ka HTTPS endpoint hai; standard providers ke liye blank chhor sakte hain.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                    OutlinedTextField(
                        value = requestCapacity,
                        onValueChange = { requestCapacity = it.filter(Char::isDigit).take(7) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Daily Request Capacity") }
                    )
                    OutlinedTextField(
                        value = tokenCapacity,
                        onValueChange = { tokenCapacity = it.filter(Char::isDigit).take(10) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Daily Token Capacity") }
                    )
                    OutlinedTextField(
                        value = priority,
                        onValueChange = { priority = it.filter(Char::isDigit).take(6) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Priority (lower number = higher priority)") }
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Enable provider", modifier = Modifier.weight(1f), fontSize = 13.sp)
                        Switch(checked = enabled, onCheckedChange = { enabled = it })
                    }
                } else {
                    Text(
                        "Advanced endpoint, daily limits aur priority optional hain. Custom provider ke liye HTTPS endpoint Advanced settings mein dein.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = !saving && !loading && displayName.isNotBlank() && modelName.isNotBlank() &&
                            (apiKey.isNotBlank() || providerId.isNotBlank()),
                        onClick = {
                            scope.launch {
                                saving = true
                                message = ""
                                try {
                                    val endpoint = endpointUrl.trim().ifBlank { defaultProviderEndpoint(protocol) }
                                    val idForSave = providerId.ifBlank { generatedProviderId(displayName, providers) }
                                    val payload = JSONObject()
                                        .put("providerId", idForSave)
                                        .put("displayName", displayName.trim())
                                        .put("modelName", modelName.trim())
                                        .put("protocol", protocol)
                                        .put("endpointUrl", endpoint)
                                        .put("dailyRequestCapacity", requestCapacity.toIntOrNull() ?: 1000)
                                        .put("dailyTokenCapacity", tokenCapacity.toLongOrNull() ?: 1000000L)
                                        .put("priority", priority.toIntOrNull() ?: 100)
                                        .put("enabled", enabled)
                                    if (apiKey.isNotBlank()) payload.put("apiKey", apiKey.trim())
                                    val saved = HubApi.saveAdminAiProvider(backendUrl, adminToken, payload)
                                    providerId = saved.optString("providerId", idForSave)
                                    apiKey = ""
                                    message = "Saved • Provider ID: $providerId"
                                    reloadProviders()
                                } catch (failure: Exception) {
                                    message = failure.message?.take(180) ?: "Provider save nahi ho saka."
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    ) { Text(if (saving) "Saving…" else if (providerId.isBlank()) "Save Provider" else "Update Provider") }
                    OutlinedButton(onClick = { clearEditor(); message = "" }, enabled = !saving) {
                        Text("Clear")
                    }
                }
                if (message.isNotBlank()) {
                    Text(message, color = if (message.startsWith("Saved")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        fontSize = 11.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text("Saved providers", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                if (loading) {
                    Text("Loading providers…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                } else if (providers.isEmpty()) {
                    Text("No provider registered yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                } else {
                    providers.forEach { item ->
                        val id = item.optString("providerId")
                        Card(shape = RoundedCornerShape(14.dp)) {
                            Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(item.optString("displayName"), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("Model: ${item.optString("modelName")} • ${providerTypeLabel(item.optString("protocol"))}",
                                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("ID: $id • Key: ${if (item.optInt("keyConfigured") == 1) "Saved" else "Not Set"} • Health: ${item.optString("healthStatus", "UNKNOWN")}",
                                    fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = {
                                        providerId = id
                                        displayName = item.optString("displayName")
                                        modelName = item.optString("modelName")
                                        protocol = item.optString("protocol", "GEMINI")
                                        endpointUrl = item.optString("endpointUrl")
                                        requestCapacity = item.optInt("dailyRequestCapacity", 1000).toString()
                                        tokenCapacity = item.optLong("dailyTokenCapacity", 1000000L).toString()
                                        priority = item.optInt("priority", 100).toString()
                                        enabled = item.optInt("enabled", if (item.optBoolean("enabled", false)) 1 else 0) == 1
                                        apiKey = ""
                                        advancedOpen = true
                                        message = "Editing $id • existing API key stays saved unless replaced."
                                    }) { Text("Edit") }
                                    TextButton(
                                        enabled = testingId.isBlank() && item.optInt("keyConfigured") == 1,
                                        onClick = {
                                            scope.launch {
                                                testingId = id
                                                message = ""
                                                try {
                                                    val tested = HubApi.testAdminAiProvider(backendUrl, adminToken, id)
                                                    message = "${item.optString("displayName")}: ${tested.optString("status")} • ${tested.optLong("latencyMs")} ms"
                                                    reloadProviders()
                                                } catch (failure: Exception) {
                                                    message = failure.message?.take(180) ?: "Provider test failed."
                                                    runCatching { reloadProviders() }
                                                } finally {
                                                    testingId = ""
                                                }
                                            }
                                        }
                                    ) { Text(if (testingId == id) "Testing…" else "Test") }
                                    TextButton(onClick = { deleteTarget = JSONObject(item.toString()) }) { Text("Delete") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete provider?") },
            text = { Text("Remove ${target.optString("displayName")} from the provider registry?") },
            confirmButton = {
                Button(onClick = {
                    val id = target.optString("providerId")
                    deleteTarget = null
                    scope.launch {
                        try {
                            HubApi.deleteAdminAiProvider(backendUrl, adminToken, id)
                            if (providerId == id) clearEditor()
                            message = "Provider deleted."
                            reloadProviders()
                        } catch (failure: Exception) {
                            message = failure.message?.take(180) ?: "Provider delete failed."
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}
