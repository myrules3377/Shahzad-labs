package com.shahzad.intelligentai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val selfAwarenessLabels = listOf(
    "likes" to ("Things I like" to "Activities, subjects, topics or things you enjoy."),
    "listensTo" to ("Music & audio I listen to" to "Music genres, podcasts, artists or audio topics you choose to mention."),
    "dislikes" to ("Things I prefer to avoid" to "Topics, sounds or content you do not want recommended."),
    "communicationPreferences" to ("How I prefer to communicate" to "For example: concise answers, step-by-step explanations or a calm tone."),
    "learningPreferences" to ("How I learn best" to "For example: examples, practice questions, diagrams or short lessons."),
    "interests" to ("My interests" to "Hobbies, skills or subjects you want to explore."),
    "selfDescription" to ("My own self-description" to "Your own words only. This is not a personality test or diagnosis.")
)

@Composable
internal fun SelfAwarenessCenter(baseUrl: String, token: String) {
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(false) }
    var consent by remember { mutableStateOf(false) }
    var savedConsent by remember { mutableStateOf(false) }
    var allowedFields by remember { mutableStateOf(emptySet<String>()) }
    var values by remember { mutableStateOf(emptyMap<String, String>()) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("Loading your self-awareness profile…") }
    var error by remember { mutableStateOf("") }

    fun loadProfile() {
        scope.launch {
            loading = true
            runCatching { HubApi.selfAwareness(baseUrl, token) }
                .onSuccess { result ->
                    enabled = result.optBoolean("enabled", false)
                    val policy = result.optJSONObject("policy") ?: JSONObject()
                    val allowed = policy.optJSONArray("allowedFields") ?: JSONArray()
                    allowedFields = (0 until allowed.length()).map { allowed.optString(it) }.toSet()
                    val profile = result.optJSONObject("profile")
                    consent = profile?.optBoolean("consented", false) == true
                    savedConsent = consent
                    val fields = profile?.optJSONObject("fields") ?: JSONObject()
                    values = selfAwarenessLabels.associate { (key, _) -> key to fields.optString(key, "") }
                    notice = if (!enabled) "This feature is currently OFF. Admin must enable it before you can use it."
                        else if (consent) "Your saved self-written summary is loaded. You can edit or revoke it anytime."
                        else "Feature is ON. Your profile is private until you explicitly consent to share it with Admin."
                    error = ""
                }
                .onFailure { error = it.message ?: "Profile load nahi ho saka." }
            loading = false
        }
    }

    LaunchedEffect(baseUrl, token) { loadProfile() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("MY SELF-AWARENESS", fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Text(
            "Apni pasand, audio interests aur learning/communication preferences khud likhein. Summary aapko bhi nazar aayegi aur sirf explicit consent ke baad authorized Admin ko bhi.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Privacy & control", fontWeight = FontWeight.SemiBold)
                Text(
                    "Koi private chat, listening history, browsing history ya behavior automatically analyze nahi hota. Koi personality diagnosis ya sensitive trait infer nahi kiya jata. Sirf woh text use hota hai jo aap khud yahan likhte hain. Password, CNIC, phone number, address, health ya financial details yahan na likhein.",
                    fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(notice, fontSize = 11.sp, color = if (enabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (enabled) {
            selfAwarenessLabels.filter { it.first in allowedFields }.forEach { (key, pair) ->
                OutlinedTextField(
                    value = values[key].orEmpty(),
                    onValueChange = { text -> values = values.toMutableMap().also { it[key] = text.take(400) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(pair.first) },
                    supportingText = { Text(pair.second, fontSize = 9.sp) },
                    minLines = if (key == "selfDescription") 3 else 2,
                    maxLines = 5
                )
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked = consent, onCheckedChange = { consent = it })
                Text("I agree that this self-written summary is stored and shared with authorized Admins. I can revoke this consent later.", fontSize = 10.sp)
            }
            Button(
                onClick = {
                    scope.launch {
                        saving = true
                        val payload = JSONObject()
                        values.forEach { (key, value) -> if (key in allowedFields) payload.put(key, value.trim()) }
                        runCatching { HubApi.saveSelfAwareness(baseUrl, token, payload) }
                            .onSuccess {
                                consent = true
                                savedConsent = true
                                notice = "Your summary is saved and visible to you and authorized Admin."
                                error = ""
                            }
                            .onFailure { error = it.message ?: "Summary save nahi hui." }
                        saving = false
                        loadProfile()
                    }
                },
                enabled = !loading && !saving && consent && allowedFields.any { !values[it].isNullOrBlank() },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (saving) "Saving…" else "Save my summary") }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        saving = true
                        runCatching { HubApi.revokeSelfAwareness(baseUrl, token) }
                            .onSuccess {
                                consent = false
                                savedConsent = false
                                values = emptyMap()
                                notice = "Consent revoked and your self-awareness profile cleared."
                                error = ""
                            }
                            .onFailure { error = it.message ?: "Consent revoke nahi ho saka." }
                        saving = false
                        loadProfile()
                    }
                },
                enabled = !saving && savedConsent,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Revoke consent & delete my summary") }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
        Text("Your summary is made only from your own entries. It describes preferences you choose to share—not who you are as a person.",
            fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
