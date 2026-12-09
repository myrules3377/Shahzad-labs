package com.shahzad.intelligentai

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SettingsGold = Color(0xFFD9BD82)
private val SettingsPanel = Color(0xCC0C303A)

@Composable
fun PersonalSettingsScreen(
    vault: SecureVault,
    userId: String,
    displayName: String,
    photoUri: String?,
    gender: String,
    accessToken: String,
    isAdmin: Boolean,
    onBack: () -> Unit,
    onProfileUpdated: (AppSession) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(userId, displayName) { mutableStateOf(displayName) }
    var selectedGender by remember(userId, gender) { mutableStateOf(gender.ifBlank { "Prefer not to say" }) }
    var selectedPhoto by remember(userId, photoUri) { mutableStateOf(photoUri) }
    var genderExpanded by remember { mutableStateOf(false) }
    var passwordEditor by remember { mutableStateOf(false) }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var currentAdminCode by remember { mutableStateOf("") }
    var newAdminCode by remember { mutableStateOf("") }
    var confirmAdminCode by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var statusIsError by remember { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            selectedPhoto = uri.toString()
            status = "Profile picture selected. Save or Deploy to apply it on this device."
            statusIsError = false
        }
    }
    suspend fun saveProfile(actionLabel: String) {
        if (busy) return
        val cleanName = name.trim()
        if (cleanName.length !in 2..80) {
            status = "Name must contain 2–80 characters."
            statusIsError = true
            return
        }
        busy = true; status = "Saving profile…"; statusIsError = false
        try {
            var refreshedToken = accessToken
            if (!isAdmin) {
                require(accessToken.isNotBlank()) { "Server session is unavailable. Sign in again before syncing profile details." }
                val response = HubApi.updateAccountProfile(vault.backendBaseUrl(), accessToken, cleanName, selectedGender)
                refreshedToken = response.optString("accessToken").ifBlank { accessToken }
                LocalAuthStore.saveUserAccessToken(vault, userId, refreshedToken)
            }
            val updated = LocalAuthStore.updateProfile(vault, userId, cleanName, selectedPhoto, selectedGender)
                .copy(accessToken = refreshedToken.takeIf { it.isNotBlank() })
            onProfileUpdated(updated)
            status = if (actionLabel == "Deploy") "Profile saved and synced successfully." else "Profile saved successfully."
        } catch (failure: Exception) {
            status = failure.message ?: "Profile could not be saved."; statusIsError = true
        } finally { busy = false }
    }
    suspend fun rotatePassword(actionLabel: String) {
        if (busy) return
        if (isAdmin) {
            if (currentAdminCode.isBlank() || newAdminCode.length !in 4..12 || newAdminCode != confirmAdminCode) {
                status = "Enter the current Admin Code and matching new 4–12 character code."; statusIsError = true; return
            }
        } else if (currentPassword.length < 8 || newPassword.length !in 8..128 || newPassword != confirmPassword) {
            status = "Enter your current password and matching new password (8–128 characters)."; statusIsError = true; return
        }
        busy = true; status = if (isAdmin) "Rotating Admin Code…" else "Rotating password and securing chat-key backup…"; statusIsError = false
        try {
            if (isAdmin) {
                require(accessToken.isNotBlank()) { "Admin server session is unavailable. Sign in again." }
                HubApi.rotateAdminAccessCode(vault.backendBaseUrl(), accessToken, currentAdminCode, newAdminCode)
            } else {
                require(accessToken.isNotBlank()) { "Server session is unavailable. Sign in again before changing the account password." }
                require(LocalAuthStore.verifyPassword(vault, userId, currentPassword.toCharArray())) { "Current password is incorrect on this device." }
                val backup = withContext(Dispatchers.Default) { MessageCrypto.createPasswordEncryptedBackup(vault, userId, newPassword.toCharArray()) }
                val response = HubApi.changeAccountPassword(vault.backendBaseUrl(), accessToken, currentPassword, newPassword, backup)
                val refreshedToken = response.optString("accessToken")
                require(refreshedToken.isNotBlank()) { "Server did not return a refreshed session." }
                LocalAuthStore.updatePasswordHash(vault, userId, newPassword.toCharArray())
                LocalAuthStore.saveUserAccessToken(vault, userId, refreshedToken)
                onProfileUpdated(AppSession(userId, displayName, photoUri, AppRole.USER, refreshedToken))
            }
            passwordEditor = false
            status = if (actionLabel == "Deploy") "Security change saved and applied successfully." else "Security change saved successfully."
        } catch (failure: Exception) {
            status = failure.message ?: "Security change failed."; statusIsError = true
        } finally {
            currentPassword = ""; newPassword = ""; confirmPassword = ""
            currentAdminCode = ""; newAdminCode = ""; confirmAdminCode = ""
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF07151B)).verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = SettingsGold) }
            Column(Modifier.weight(1f)) {
                Text("SETTINGS", color = SettingsGold, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Personal Information & Security", color = Color(0xFFBCE8E4), fontSize = 11.sp)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = SettingsPanel), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, Color(0x3345D6CF))) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text("PERSONAL INFORMATION", color = SettingsGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    AsyncImage(model = selectedPhoto?.takeIf { it.isNotBlank() } ?: R.drawable.profile_avatar, contentDescription = "Your profile picture",
                        modifier = Modifier.size(76.dp).clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    Column(Modifier.weight(1f)) {
                        Text(name.ifBlank { "Your profile" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(if (isAdmin) "Administrator account" else "Member account", color = Color(0xFFBCE8E4), fontSize = 10.sp)
                        OutlinedButton(onClick = { photoPicker.launch(arrayOf("image/*")) }, enabled = !busy) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("Change Picture")
                        }
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it.take(80) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Full Name") })
                OutlinedTextField(value = userId, onValueChange = {}, readOnly = true, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("User ID • Fixed") }, leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) })
                Box(Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { genderExpanded = true }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("Gender: $selectedGender") }
                    DropdownMenu(expanded = genderExpanded, onDismissRequest = { genderExpanded = false }) {
                        listOf("Male", "Female", "Other / Non-binary", "Prefer not to say").forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = { selectedGender = option; genderExpanded = false })
                        }
                    }
                }
                Text("Profile picture is stored securely on this device. Name and gender sync with your account when online.", color = Color(0xFFBCE8E4), fontSize = 10.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedButton(onClick = { scope.launch { saveProfile("Save") } }, modifier = Modifier.weight(1f), enabled = !busy) { Text("Save") }
                    Button(onClick = { scope.launch { saveProfile("Deploy") } }, modifier = Modifier.weight(1f), enabled = !busy) { Text("Deploy") }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = SettingsPanel), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, Color(0x3345D6CF))) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = SettingsGold); Spacer(Modifier.width(8.dp))
                    Text("SECURITY", color = SettingsGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Text(if (isAdmin) "Rotate your server Admin access code. The existing code is never displayed."
                    else "Your current password is never displayed or returned. Password rotation also re-encrypts your private chat-key backup.",
                    color = Color(0xFFBCE8E4), fontSize = 10.sp)
                if (!passwordEditor) {
                    Button(onClick = { passwordEditor = true; status = "" }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (isAdmin) "Rotate Admin Code" else "Rotate / Change Password")
                    }
                } else {
                    if (isAdmin) {
                        OutlinedTextField(currentAdminCode, { currentAdminCode = it.take(12) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("Current Admin Code") }, visualTransformation = PasswordVisualTransformation())
                        OutlinedTextField(newAdminCode, { newAdminCode = it.take(12) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("New Admin Code (4–12 characters)") }, visualTransformation = PasswordVisualTransformation())
                        OutlinedTextField(confirmAdminCode, { confirmAdminCode = it.take(12) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("Confirm New Admin Code") }, visualTransformation = PasswordVisualTransformation())
                    } else {
                        OutlinedTextField(currentPassword, { currentPassword = it.take(128) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("Current Password • Verification") }, visualTransformation = PasswordVisualTransformation())
                        OutlinedTextField(newPassword, { newPassword = it.take(128) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("New Password (8–128 characters)") }, visualTransformation = PasswordVisualTransformation())
                        OutlinedTextField(confirmPassword, { confirmPassword = it.take(128) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("Confirm New Password") }, visualTransformation = PasswordVisualTransformation())
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        OutlinedButton(onClick = {
                            passwordEditor = false; currentPassword = ""; newPassword = ""; confirmPassword = ""
                            currentAdminCode = ""; newAdminCode = ""; confirmAdminCode = ""
                        }, modifier = Modifier.weight(1f), enabled = !busy) { Text("Cancel") }
                        OutlinedButton(onClick = { scope.launch { rotatePassword("Save") } }, modifier = Modifier.weight(1f), enabled = !busy) { Text("Save") }
                        Button(onClick = { scope.launch { rotatePassword("Deploy") } }, modifier = Modifier.weight(1f), enabled = !busy) { Text("Deploy") }
                    }
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, color = if (statusIsError) MaterialTheme.colorScheme.error else Color(0xFF79D8A8), fontSize = 11.sp)
        Spacer(Modifier.height(20.dp))
    }
}
