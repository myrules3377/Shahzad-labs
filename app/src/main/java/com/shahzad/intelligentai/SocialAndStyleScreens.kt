package com.shahzad.intelligentai

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class AdvanceContact(val id: String, val name: String)

private fun readAdvanceContacts(vault: SecureVault): List<AdvanceContact> {
    val json = runCatching { JSONArray(vault.get("advance_contacts") ?: "[]") }.getOrElse { JSONArray() }
    return (0 until json.length()).mapNotNull { i ->
        json.optJSONObject(i)?.let { AdvanceContact(it.optString("id"), it.optString("name")) }
    }.filter { it.id.length == 7 && it.name.isNotBlank() }
}

private fun saveAdvanceContacts(vault: SecureVault, contacts: List<AdvanceContact>) {
    val json = JSONArray()
    contacts.forEach { json.put(JSONObject().put("id", it.id).put("name", it.name)) }
    vault.put("advance_contacts", json.toString())
}

@Composable
internal fun AdvanceChatScreen(vault: SecureVault) {
    val context = LocalContext.current
    val myId = remember {
        vault.get("vip_id") ?: (1000000..9999999).random().toString().also { vault.put("vip_id", it) }
    }
    var contacts by remember { mutableStateOf(readAdvanceContacts(vault)) }
    var selected by remember { mutableStateOf<AdvanceContact?>(null) }
    var showNewContact by remember { mutableStateOf(false) }
    var contactId by remember { mutableStateOf("") }
    var contactName by remember { mutableStateOf("") }
    var confirmContact by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var thread by remember(selected?.id) {
        mutableStateOf(selected?.let { vault.get("advance_chat_${it.id}") }.orEmpty())
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Welcome to Advance Chat", color = Color(0xFFD9BD82), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Your VIP ID: $myId", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
        Text("Contacts", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (selected == null) {
            if (contacts.isEmpty()) {
                Text("Abhi koi contact add nahi hua. New Contact se 7-digit ID aur naam enter karein.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(contacts, key = { it.id }) { contact ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { selected = contact },
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0xFFD9BD82).copy(alpha = .35f))
                    ) {
                        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(Modifier.size(40.dp), shape = CircleShape, color = Color(0xFF193D35)) {
                                Box(contentAlignment = Alignment.Center) { Text(contact.name.take(1).uppercase(), color = Color.White) }
                            }
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(contact.name, fontWeight = FontWeight.SemiBold)
                                Text("VIP ID: ${contact.id}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("›", fontSize = 22.sp, color = Color(0xFFD9BD82))
                        }
                    }
                }
            }
            Button(onClick = { showNewContact = true; contactId = ""; contactName = ""; confirmContact = false },
                modifier = Modifier.fillMaxWidth()) { Text("＋  New Contact") }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { selected = null }) { Text("← Contacts") }
                Column {
                    Text(selected!!.name, fontWeight = FontWeight.Bold)
                    Text(selected!!.id, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Surface(Modifier.weight(1f).fillMaxWidth(), color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(16.dp)) {
                Text(thread.ifBlank { "Chat abhi khaali hai." }, Modifier.padding(12.dp))
            }
            OutlinedTextField(message, { message = it }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Message") }, maxLines = 3)
            Button(onClick = {
                if (message.isNotBlank()) {
                    thread = (thread + if (thread.isBlank()) "" else "\n" + "You: " + message).trim()
                    vault.put("advance_chat_${selected!!.id}", thread)
                    message = ""
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Send") }
            Text("Yeh abhi is device par local chat record hai; doosre user ko message deliver nahi hota.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (showNewContact) {
        AlertDialog(
            onDismissRequest = { showNewContact = false },
            title = { Text(if (confirmContact) "Confirm contact" else "New Contact") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(contactId, { contactId = it.filter(Char::isDigit).take(7) },
                        label = { Text("7-digit VIP ID") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true)
                    if (confirmContact) {
                        Text("Contact name: $contactName", fontWeight = FontWeight.Bold)
                        Text("Kya yeh naam sahi hai? Confirm karne par contact aapki local list mein add hoga.")
                    } else {
                        OutlinedTextField(contactName, { contactName = it }, label = { Text("Contact name") }, singleLine = true)
                        Text("Automatic VIP directory lookup abhi connected nahi. Is liye naam manually enter karna hoga.",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (!confirmContact && contactId.length == 7 && contactName.isNotBlank()) confirmContact = true
                    else if (confirmContact) {
                        val updated = (contacts.filterNot { it.id == contactId } + AdvanceContact(contactId, contactName))
                        contacts = updated
                        saveAdvanceContacts(vault, updated)
                        showNewContact = false
                        confirmContact = false
                    }
                }, enabled = contactId.length == 7 && contactName.isNotBlank()) {
                    Text(if (confirmContact) "Confirm & Add" else "Continue")
                }
            },
            dismissButton = { TextButton(onClick = { showNewContact = false }) { Text("Cancel") } }
        )
    }
}

@Composable
internal fun StatusScreen(vault: SecureVault) {
    val context = LocalContext.current
    var statusText by remember { mutableStateOf("") }
    var mediaUri by remember { mutableStateOf<Uri?>(null) }
    var privacy by remember { mutableStateOf("All Viewers") }
    var contacts by remember { mutableStateOf(readAdvanceContacts(vault)) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var savedStatus by remember { mutableStateOf(vault.get("my_status_text").orEmpty()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            mediaUri = uri
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("My Status", fontSize = 22.sp, color = Color(0xFFD9BD82), fontWeight = FontWeight.Bold)
        OutlinedTextField(statusText, { statusText = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text("Text status") }, minLines = 3)
        OutlinedButton(onClick = { picker.launch(arrayOf("image/*", "video/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Choose picture or video")
        }
        Text(mediaUri?.lastPathSegment ?: "No media selected", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Who can see your status?", fontWeight = FontWeight.SemiBold)
        listOf("All Viewers", "Only Me", "Few").forEach { option ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = privacy == option, onClick = { privacy = option })
                Text(option)
            }
        }
        if (privacy == "Few") {
            Text("Selected contacts", color = Color(0xFFD9BD82), fontWeight = FontWeight.Bold)
            if (contacts.isEmpty()) Text("Pehle Advance Chat mein contacts add karein.")
            contacts.forEach { contact ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = contact.id in chosen, onCheckedChange = { checked ->
                        chosen = if (checked) chosen + contact.id else chosen - contact.id
                    })
                    Text("${contact.name} • ${contact.id}", fontSize = 13.sp)
                }
            }
        }
        Button(onClick = {
            val record = JSONObject()
                .put("text", statusText)
                .put("media_uri", mediaUri?.toString().orEmpty())
                .put("privacy", privacy)
                .put("allowed_ids", JSONArray(chosen.toList()))
            vault.put("my_status_text", record.toString())
            savedStatus = record.toString()
        }, enabled = statusText.isNotBlank() || mediaUri != null, modifier = Modifier.fillMaxWidth()) {
            Text("Post Status")
        }
        if (savedStatus.isNotBlank()) {
            Divider()
            Text("Saved on this device", fontWeight = FontWeight.Bold)
            Text(savedStatus, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Status abhi sirf isi device par save hota hai; contacts ko online publish nahi hota.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun fontForStyle(style: String): FontFamily = when (style) {
    "Creative", "Handwritten" -> FontFamily.Cursive
    "Classic", "Formal" -> FontFamily.Serif
    "Developer", "Technical" -> FontFamily.Monospace
    else -> FontFamily.SansSerif
}

internal fun typographyForStyle(style: String): Typography {
    val family = fontForStyle(style)
    val base = Typography()
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family)
    )
}

@Composable
internal fun LanguageStyleScreen(vault: SecureVault) {
    val styles = listOf("Professional", "Casual", "Roman Urdu", "Formal", "Creative", "Friendly", "Academic", "Simple", "Classic", "Developer", "Technical", "Handwritten")
    var selected by remember { mutableStateOf(vault.get("language_style") ?: "Professional") }
    var profileName by remember { mutableStateOf(vault.get("profile_name") ?: "") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("Profile", fontSize = 18.sp, color = Color(0xFFD9BD82), fontWeight = FontWeight.Bold)
        OutlinedTextField(profileName, { profileName = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true)
        Text("Language Style", fontSize = 22.sp, color = Color(0xFFD9BD82), fontWeight = FontWeight.Bold)
        Text("Style choose karein; preview neeche nazar aayega.")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(styles) { style ->
                Row(Modifier.fillMaxWidth().clickable { selected = style }.padding(7.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected == style, onClick = { selected = style })
                    Text(style, modifier = Modifier.weight(1f))
                    Text("Aa", fontFamily = fontForStyle(style), fontSize = 20.sp, color = Color(0xFFD9BD82))
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Preview • $selected", fontWeight = FontWeight.Bold)
                Text("Welcome to Shahzad premium — a clear and helpful assistant.",
                    fontFamily = fontForStyle(selected), fontSize = 17.sp)
            }
        }
        Button(onClick = { vault.put("language_style", selected); vault.put("profile_name", profileName.ifBlank { "User" }) }, modifier = Modifier.fillMaxWidth()) {
            Text("Save profile & apply style")
        }
    }
}
