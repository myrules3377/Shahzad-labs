package com.shahzad.intelligentai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray

internal object AdvanceChatPolicyContent {
    val defaults = listOf(
        "Purpose and scope\nAdvance Chat provides private conversations, groups, channels, status updates and media sharing. Use it only for lawful communication.",
        "Account and identity\nYour VIP ID and profile details identify your account. Keep your sign-in credentials private and report suspected account misuse.",
        "Acceptable use\nDo not use the platform for threats, harassment, fraud, impersonation, illegal content or unauthorized access to another person's account.",
        "Contacts and groups\nContact names may be saved in your account. Group members can see content shared in that group. Check the audience before sending.",
        "Status audience\nAll Viewers is limited to contacts saved by the status owner. Only Me is visible only to the owner. Few is limited to the selected saved contacts.",
        "Status duration and visibility\nStatuses may expire automatically. Recipients may still capture or copy information while it is visible. Do not post sensitive information.",
        "Messages and media\nMessages are encrypted on the sender device with AES-256-GCM. The message key is wrapped for each intended recipient and the disclosed Admin public key. The Worker stores and relays encrypted envelopes; plaintext decryption happens on an authorized recipient device. The Admin private key remains in the Admin device SecureVault. Admin review is locally decrypted and audited; this is not an Admin-inaccessible service.",
        "Security controls\nUse a strong unique password, protect your device, install app updates and sign out on shared devices. No software can promise absolute security.",
        "Moderation and reports\nThe platform may review reported content and account activity to investigate abuse, protect users and enforce these terms. Eligible messages may also be locally decrypted on the authorized Admin device as described in the explicit Admin-recipient disclosure.",
        "Data storage\nAccount data, message records, media metadata and operational logs may be stored on platform infrastructure and service providers used to operate the app.",
        "Admin permissions\nAuthorized administrators can manage platform settings, user accounts and operational records. For messages sent after Admin key registration, the Admin device is an explicitly disclosed encrypted recipient and may decrypt content locally for safety and moderation; access is audited. The Worker does not receive the Admin private key or plaintext message content.",
        "Legal compliance\nInformation may be retained or disclosed when required by applicable law, valid legal process or an urgent safety obligation.",
        "Backups and deletion\nBackups and safety archives may remain for a limited period after deletion where needed for reliability, dispute handling, security or legal compliance.",
        "Your choices and responsibility\nReview the recipient and audience before sharing. Stop using Advance Chat if you do not accept these terms. Contact the platform administrator for policy questions.",
        "IMPORTANT DATA ACCESS DISCLOSURE\nSecure Server-Managed Chat with Admin Review\nMessages device par AES-256-GCM se encrypt hote hain. Har message ki encryption key intended recipients aur registered Admin public key ke liye alag wrap hoti hai. Worker ko plaintext ya Admin private key nahi milti. Authorized Admin apne registered device par private key se eligible messages locally decrypt kar sakta hai. Admin user safety, moderation aur security ke liye eligible messages, shared content, account records aur app activity/security logs review kar sakta hai. Admin message access aur actions audit hote hain. Purane messages jo Admin key ke liye wrap nahi hue thay, decrypt nahi honge. Yeh Admin-inaccessible end-to-end encrypted service nahi hai. I Agree dabane se aap is data access ko samajh kar accept karte hain."
    )
}

@Composable
internal fun AdvanceChatPolicyScreen(
    baseUrl: String,
    token: String,
    onBack: () -> Unit,
    onAgree: () -> Unit
) {
    var readingFull by remember { mutableStateOf(false) }
    var policyAcknowledged by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(1) }
    var pages by remember { mutableStateOf(AdvanceChatPolicyContent.defaults) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(baseUrl, token) {
        runCatching {
            val config = HubApi.publicUiConfig(baseUrl, token)
            val stored = config.optJSONArray("advancePolicyPages")
            if (stored != null && stored.length() in 1..100) {
                pages = (0 until stored.length()).map { stored.optString(it) }.mapIndexed { index, text ->
                    text.ifBlank { "Page ${index + 1}\nNo additional policy text provided." }
                }
            }
        }
        loading = false
    }
    Surface(Modifier.fillMaxSize(), color = Color(0xFF07151B)) {
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = if (readingFull) { { readingFull = false } } else onBack) {
                    Text(if (readingFull) "Back to Consent" else "Back", color = Color(0xFFFFD58A))
                }
                Spacer(Modifier.weight(1f))
                Text("ADVANCE CHAT POLICY", color = Color(0xFFFFD58A), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            if (!readingFull) {
                Text("Consent & Privacy Notice", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 23.sp)
                Text("Advance Chat kholne se pehle policy parhna aur samajhna zaroori hai.", color = Color(0xFFB9C9C4))
                Text("Yeh Secure Server-Managed Chat hai. Messages aur data server par store ho sakte hain. Authorized Admin safety, moderation aur legal compliance ke liye chats aur messages access/review kar sakta hai. Isay End-to-End Encrypted ya Admin-inaccessible service na samjhein.",
                    color = Color.White, fontSize = 14.sp)
                OutlinedButton(onClick = { readingFull = true; page = 1 }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (loading) "Loading policy…" else "Read Full ${pages.size}-Page Policy & Terms", color = Color(0xFFFFD58A))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = policyAcknowledged, onCheckedChange = { policyAcknowledged = it })
                    Text("I have read and understood this policy, including Admin access to eligible messages and activity records.", color = Color.White, fontSize = 11.sp)
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = onAgree, enabled = policyAcknowledged && !loading, modifier = Modifier.fillMaxWidth()) {
                    Text("I Agree & Continue")
                }
                Text("Aap agree na karein to Advance Chat open nahi hoga.", color = Color(0xFFB9C9C4), fontSize = 11.sp)
            } else {
                Text("Page $page of ${pages.size}", color = Color(0xFFFFD58A), fontWeight = FontWeight.Bold)
                Surface(Modifier.weight(1f).fillMaxWidth(), color = Color(0xFF10251F), shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
                        Text(pages[page - 1], color = Color.White, fontSize = 15.sp, lineHeight = 23.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { page = (page - 1).coerceAtLeast(1) }, enabled = page > 1, modifier = Modifier.weight(1f)) { Text("Previous") }
                    Button(onClick = { if (page < pages.size) page++ else readingFull = false }, modifier = Modifier.weight(1f)) {
                        Text(if (page == pages.size) "Back to Consent" else "Next Page")
                    }
                }
            }
        }
    }
}
