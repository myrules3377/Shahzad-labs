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

@Composable
internal fun AdvanceChatPolicyScreen(onBack: () -> Unit, onAgree: () -> Unit) {
    var readingFull by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(1) }
    val pages = listOf(
        "Purpose and scope\nAdvance Chat provides private conversations, groups, channels, status updates and media sharing. Use it only for lawful communication.",
        "Account and identity\nYour VIP ID and profile details identify your account. Keep your sign-in credentials private and report suspected account misuse.",
        "Acceptable use\nDo not use the platform for threats, harassment, fraud, impersonation, illegal content or unauthorized access to another person's account.",
        "Contacts and groups\nContact names may be saved in your account. Group members can see content shared in that group. Check the audience before sending.",
        "Status audience\nAll Viewers is limited to contacts saved by the status owner. Only Me is visible only to the owner. Few is limited to the selected saved contacts.",
        "Status duration and visibility\nStatuses may expire automatically. Recipients may still capture or copy information while it is visible. Do not post sensitive information.",
        "Messages and media\nMessages and media are transmitted to platform servers for delivery and storage. Availability depends on network connectivity and service configuration.",
        "Security controls\nUse a strong unique password, protect your device, install app updates and sign out on shared devices. No software can promise absolute security.",
        "Moderation and reports\nThe platform may review reported content and account activity to investigate abuse, protect users and enforce these terms.",
        "Data storage\nAccount data, message records, media metadata and operational logs may be stored on platform infrastructure and service providers used to operate the app.",
        "Admin permissions\nAuthorized administrators can manage platform settings, user accounts, service availability and operational records according to their assigned permissions.",
        "Legal compliance\nInformation may be retained or disclosed when required by applicable law, valid legal process or an urgent safety obligation.",
        "Backups and deletion\nBackups and safety archives may remain for a limited period after deletion where needed for reliability, dispute handling, security or legal compliance.",
        "Your choices and responsibility\nReview the recipient and audience before sharing. Stop using Advance Chat if you do not accept these terms. Contact the platform administrator for policy questions.",
        "IMPORTANT DATA ACCESS DISCLOSURE\nSecure Server-Managed Chat\nIs platform par aap ke messages aur data safety, moderation, aur legal/government compliance ke liye server par mehfooz rakhe jate hain, aur Admin zaroorat padne par saare chats aur messages ko review aur access kar sakta hai. 'I Agree' dabane ka matlab hai ke aap is baat se 100% waqif aur razamand hain."
    )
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
                    Text("Read Full 15-Page Policy & Terms", color = Color(0xFFFFD58A))
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = onAgree, modifier = Modifier.fillMaxWidth()) {
                    Text("I Agree & Continue")
                }
                Text("Aap agree na karein to Advance Chat open nahi hoga.", color = Color(0xFFB9C9C4), fontSize = 11.sp)
            } else {
                Text("Page $page of 15", color = Color(0xFFFFD58A), fontWeight = FontWeight.Bold)
                Surface(Modifier.weight(1f).fillMaxWidth(), color = Color(0xFF10251F), shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
                        Text(pages[page - 1], color = Color.White, fontSize = 15.sp, lineHeight = 23.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { page = (page - 1).coerceAtLeast(1) }, enabled = page > 1, modifier = Modifier.weight(1f)) { Text("Previous") }
                    Button(onClick = { if (page < 15) page++ else readingFull = false }, modifier = Modifier.weight(1f)) {
                        Text(if (page == 15) "Back to Consent" else "Next Page")
                    }
                }
            }
        }
    }
}
