package com.shahzad.intelligentai

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class AppRole { USER, ADMIN }

data class AppSession(
    val userId: String,
    val displayName: String,
    val photoUri: String?,
    val role: AppRole,
    val accessToken: String? = null
)

object LocalAuthStore {
    private const val ITERATIONS = 210_000
    private const val KEY_BITS = 256

    fun restore(vault: SecureVault): AppSession? {
        if (vault.get("session_active") != "true") return null
        val id = vault.get("session_user_id").orEmpty()
        val name = vault.get("session_display_name").orEmpty()
        val role = if (vault.get("session_role") == "ADMIN") AppRole.ADMIN else AppRole.USER
        if (id.isBlank() || name.isBlank()) return null
        if (role == AppRole.ADMIN && vault.get("session_admin_token").isNullOrBlank()) return null
        if (role == AppRole.USER && !vault.has("account_${id}_password_hash")) return null
        val token = if (role == AppRole.ADMIN) vault.get("session_admin_token") else vault.get("session_access_token")
        return AppSession(id, name, vault.get("session_photo_uri"), role, token)
    }

    fun register(vault: SecureVault, id: String, name: String, password: CharArray, photoUri: String?): AppSession {
        require(id.matches(Regex("^\\d{7}$"))) { "ID exactly 7 digits ka hona chahiye." }
        require(name.trim().length >= 2) { "Apna naam enter karein." }
        require(password.size >= 8) { "Password kam az kam 8 characters ka rakhein." }
        require(!vault.has("account_${id}_password_hash")) { "Yeh 7-digit ID pehle se registered hai." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(password, salt)
        vault.put("account_${id}_salt", android.util.Base64.encodeToString(salt, android.util.Base64.NO_WRAP))
        vault.put("account_${id}_password_hash", android.util.Base64.encodeToString(hash, android.util.Base64.NO_WRAP))
        vault.put("account_${id}_name", name.trim())
        vault.put("account_${id}_photo", photoUri.orEmpty())
        val ids = runCatching { JSONArray(vault.get("account_ids") ?: "[]") }.getOrElse { JSONArray() }
        if ((0 until ids.length()).none { ids.optString(it) == id }) {
            ids.put(id)
            vault.put("account_ids", ids.toString())
        }
        password.fill('\u0000')
        return startUserSession(vault, id)
    }

    fun login(vault: SecureVault, id: String, password: CharArray): AppSession {
        require(id.matches(Regex("^\\d{7}$"))) { "7-digit ID enter karein." }
        val saltText = vault.get("account_${id}_salt") ?: throw IllegalArgumentException("Account nahi mila.")
        val expectedText = vault.get("account_${id}_password_hash") ?: throw IllegalArgumentException("Account nahi mila.")
        val salt = android.util.Base64.decode(saltText, android.util.Base64.NO_WRAP)
        val expected = android.util.Base64.decode(expectedText, android.util.Base64.NO_WRAP)
        val actual = derive(password, salt)
        password.fill('\u0000')
        require(MessageDigest.isEqual(expected, actual)) { "ID ya password durust nahi." }
        return startUserSession(vault, id)
    }

    private fun startUserSession(vault: SecureVault, id: String): AppSession {
        val name = vault.get("account_${id}_name").orEmpty().ifBlank { "User" }
        val photo = vault.get("account_${id}_photo").orEmpty().ifBlank { null }
        vault.put("session_active", "true")
        vault.put("session_user_id", id)
        vault.put("session_display_name", name)
        vault.put("session_photo_uri", photo.orEmpty())
        vault.put("session_role", "USER")
        vault.remove("session_admin_token")
        val token = vault.get("account_${id}_access_token")
        if (token.isNullOrBlank()) vault.remove("session_access_token") else vault.put("session_access_token", token)
        return AppSession(id, name, photo, AppRole.USER, token)
    }

    fun hasAccount(vault: SecureVault, id: String): Boolean = vault.has("account_${id}_password_hash")

    fun saveUserAccessToken(vault: SecureVault, id: String, token: String) {
        require(token.isNotBlank())
        vault.put("account_${id}_access_token", token)
        vault.put("session_access_token", token)
    }

    fun startAdminSession(vault: SecureVault, token: String, baseUrl: String): AppSession {
        require(token.isNotBlank()) { "Admin server ne access token return nahi kiya." }
        vault.put("hub_backend_url", baseUrl.trim().trimEnd('/'))
        vault.put("session_admin_token", token)
        vault.put("session_access_token", token)
        vault.put("session_active", "true")
        vault.put("session_user_id", "admin")
        vault.put("session_display_name", "Administrator")
        vault.put("session_photo_uri", "")
        vault.put("session_role", "ADMIN")
        return AppSession("admin", "Administrator", null, AppRole.ADMIN, token)
    }

    fun logout(vault: SecureVault) {
        listOf("session_active", "session_user_id", "session_display_name", "session_photo_uri",
            "session_role", "session_admin_token", "session_access_token").forEach(vault::remove)
    }

    fun walkthroughDone(vault: SecureVault, id: String): Boolean =
        vault.get("vip_walkthrough_${id}") == "true"

    fun completeWalkthrough(vault: SecureVault, id: String) {
        vault.put("vip_walkthrough_${id}", "true")
    }

    fun accountIds(vault: SecureVault): List<String> {
        val ids = runCatching { JSONArray(vault.get("account_ids") ?: "[]") }.getOrElse { JSONArray() }
        return (0 until ids.length()).map { ids.optString(it) }.filter { it.matches(Regex("^\\d{7}$")) }
    }

    private fun derive(password: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_BITS)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
}

@Composable
fun AuthGatewayScreen(
    vault: SecureVault,
    onAuthenticated: (AppSession) -> Unit
) {
    var registerMode by remember { mutableStateOf(false) }
    var adminMode by remember { mutableStateOf(false) }
    var userId by remember { mutableStateOf("") }
    var userName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<String?>(null) }
    var serverUrl by remember { mutableStateOf(vault.get("hub_backend_url").orEmpty()) }
    var adminUrl by remember { mutableStateOf(vault.get("hub_backend_url").orEmpty()) }
    var adminConfigured by remember { mutableStateOf<Boolean?>(null) }
    var setupToken by remember { mutableStateOf("") }
    var masterCode by remember { mutableStateOf("") }
    var confirmMasterCode by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(adminMode, adminUrl) {
        if (adminMode && adminUrl.startsWith("https://")) {
            adminConfigured = runCatching { HubApi.adminSetupStatus(adminUrl) }.getOrNull()
        } else if (adminMode) adminConfigured = null
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            photoUri = uri.toString()
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF041B25)), contentAlignment = Alignment.Center) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(20.dp).heightIn(max = 720.dp),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xDD0C303A)),
            border = BorderStroke(1.dp, Color(0xFF45D6CF))
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(if (adminMode) Icons.Default.AdminPanelSettings else Icons.Default.Person,
                    contentDescription = null, tint = Color(0xFFFFD58A), modifier = Modifier.size(40.dp).align(Alignment.CenterHorizontally))
                Text("Welcome", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text(
                    if (adminMode) "Administrator gateway" else if (registerMode) "Create your account" else "Sign in to your workspace",
                    color = Color(0xFFBCE8E4), modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                if (!adminMode) {
                    OutlinedTextField(serverUrl, { serverUrl = it.trim().take(240); error = "" },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Shared server URL (HTTPS, optional)") })
                    Text("Online chat aur central feedback ke liye apne admin se Render HTTPS server URL le kar yahan save karein.",
                        color = Color(0xFFBCE8E4), fontSize = 10.sp)
                    OutlinedButton(onClick = {
                        runCatching {
                            val uri = java.net.URI(serverUrl.trim().trimEnd('/'))
                            require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.query == null && uri.fragment == null)
                            vault.put("hub_backend_url", uri.toString().trimEnd('/'))
                            adminUrl = uri.toString().trimEnd('/')
                            error = "Server URL saved."
                        }.onFailure { error = "Valid HTTPS server URL enter karein." }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Save server URL") }
                    OutlinedTextField(userId, { userId = it.filter(Char::isDigit).take(7); error = "" },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("7-digit ID") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    if (registerMode) {
                        OutlinedTextField(userName, { userName = it.take(60); error = "" },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Full name") })
                        OutlinedButton(onClick = { photoPicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(8.dp))
                            Text(if (photoUri == null) "Choose profile picture" else "Profile picture selected")
                        }
                    }
                    OutlinedTextField(password, { password = it; error = "" },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Password") }, visualTransformation = PasswordVisualTransformation())
                    Button(
                        enabled = !busy,
                        onClick = {
                            error = ""
                            if (userId.length != 7 || password.length < 8) {
                                error = "7-digit ID aur kam az kam 8-character password enter karein."
                            } else if (userId == "0000000") {
                                error = "Yeh ID reserved hai. Koi doosri 7-digit ID use karein."
                            } else {
                                busy = true
                                scope.launch {
                                    try {
                                        val normalizedServer = serverUrl.trim().trimEnd('/')
                                        vault.put("hub_backend_url", normalizedServer)
                                        val hasLocalAccount = LocalAuthStore.hasAccount(vault, userId)
                                        var centralToken: String? = null

                                        if (normalizedServer.isNotBlank()) {
                                            if (registerMode) {
                                                if (hasLocalAccount) {
                                                    // Link an existing device-local account to the shared server after checking its password.
                                                    LocalAuthStore.login(vault, userId, password.toCharArray())
                                                }
                                                val publicKey = MessageCrypto.ensureKeyPair(vault, userId)
                                                centralToken = HubApi.register(normalizedServer, userId, userName.ifBlank {
                                                    vault.get("account_${userId}_name").orEmpty().ifBlank { "User" }
                                                }, password, publicKey)
                                                val backup = MessageCrypto.createPasswordEncryptedBackup(vault, userId, password.toCharArray())
                                                HubApi.saveKeyBackup(normalizedServer, centralToken, backup)
                                                if (!hasLocalAccount) {
                                                    LocalAuthStore.register(vault, userId, userName, password.toCharArray(), photoUri)
                                                }
                                            } else {
                                                val loginResponse = HubApi.loginAccount(normalizedServer, userId, password)
                                                centralToken = loginResponse.getString("accessToken")
                                                val remoteUser = loginResponse.optJSONObject("user") ?: JSONObject()
                                                val remotePublicKey = remoteUser.optString("publicKey")
                                                val backupResponse = HubApi.getKeyBackup(normalizedServer, centralToken)
                                                val backup = backupResponse.optJSONObject("backup")
                                                    ?: loginResponse.optJSONObject("privateKeyBackup")
                                                val localPublicKey = vault.get("hub_rsa_public_${userId}")
                                                val localPrivateExists = vault.has("hub_rsa_private_${userId}")

                                                if (!localPrivateExists || localPublicKey != remotePublicKey) {
                                                    require(backup != null) {
                                                        "Is account ka encrypted chat-key backup server par nahi mila. Pehle original phone par new version se login karke backup create karein."
                                                    }
                                                    val restored = MessageCrypto.restorePasswordEncryptedBackup(
                                                        vault, userId, password.toCharArray(), backup
                                                    )
                                                    require(restored == remotePublicKey) {
                                                        "Server public key aur encrypted key backup match nahi karte."
                                                    }
                                                } else if (backup == null) {
                                                    val newBackup = MessageCrypto.createPasswordEncryptedBackup(
                                                        vault, userId, password.toCharArray()
                                                    )
                                                    HubApi.saveKeyBackup(normalizedServer, centralToken, newBackup)
                                                }

                                                if (hasLocalAccount) {
                                                    LocalAuthStore.login(vault, userId, password.toCharArray())
                                                } else {
                                                    val remoteName = remoteUser.optString("displayName").ifBlank { "User" }
                                                    LocalAuthStore.register(vault, userId, remoteName, password.toCharArray(), photoUri)
                                                }
                                            }
                                        } else {
                                            require(hasLocalAccount || registerMode) {
                                                "Online server URL set karein, ya pehle is device par account register karein."
                                            }
                                            if (registerMode) {
                                                require(!hasLocalAccount) { "Yeh ID is device par pehle se registered hai. Login karein." }
                                                LocalAuthStore.register(vault, userId, userName, password.toCharArray(), photoUri)
                                            } else {
                                                LocalAuthStore.login(vault, userId, password.toCharArray())
                                            }
                                        }

                                        if (!centralToken.isNullOrBlank()) LocalAuthStore.saveUserAccessToken(vault, userId, centralToken)
                                        onAuthenticated(LocalAuthStore.restore(vault) ?: throw IllegalStateException("Account session restore nahi hui."))
                                    } catch (e: Exception) {
                                        error = e.message ?: "Account action failed."
                                    } finally {
                                        password = ""
                                        busy = false
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(if (registerMode) "Create account" else "Login")
                    }
                    TextButton(onClick = { registerMode = !registerMode; error = "" }) {
                        Text(if (registerMode) "Already registered? Login" else "New user? Create account", color = Color(0xFF9DEBE3))
                    }
                    HorizontalDivider(color = Color(0x5560CFC7))
                    TextButton(onClick = { adminMode = true; error = "" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Administrator access", color = Color(0xFFFFD58A))
                    }
                } else {
                    OutlinedTextField(adminUrl, { adminUrl = it.trim(); error = ""; adminConfigured = null },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Live HTTPS server URL") })
                    OutlinedButton(onClick = {
                        scope.launch { adminConfigured = runCatching { HubApi.adminSetupStatus(adminUrl) }.getOrNull() }
                    }, enabled = adminUrl.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Check server setup") }
                    when (adminConfigured) {
                        false -> {
                            Text("First-time admin setup: pehle Render Dashboard → Environment mein ADMIN_SETUP_TOKEN set karein. Yeh admin master code nahi; one-time setup protection hai.",
                                color = Color(0xFFBCE8E4), fontSize = 11.sp)
                            OutlinedTextField(setupToken, { setupToken = it; error = "" },
                                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("One-time server setup token") },
                                visualTransformation = PasswordVisualTransformation())
                            OutlinedTextField(masterCode, { masterCode = it; error = "" },
                                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Create new admin master code (10+ characters)") },
                                visualTransformation = PasswordVisualTransformation())
                            OutlinedTextField(confirmMasterCode, { confirmMasterCode = it; error = "" },
                                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Confirm new master code") },
                                visualTransformation = PasswordVisualTransformation())
                            Button(
                                enabled = !busy && setupToken.isNotBlank() && masterCode.length >= 10 && masterCode == confirmMasterCode,
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        try {
                                            val token = HubApi.adminSetup(adminUrl, setupToken, masterCode)
                                            vault.put("hub_backend_url", adminUrl.trim().trimEnd('/'))
                                            onAuthenticated(LocalAuthStore.startAdminSession(vault, token, adminUrl))
                                        } catch (e: Exception) { error = e.message ?: "Admin setup failed." }
                                        finally { setupToken = ""; masterCode = ""; confirmMasterCode = ""; busy = false }
                                    }
                                }, modifier = Modifier.fillMaxWidth()
                            ) { Text(if (busy) "Creating secure admin..." else "Create administrator") }
                        }
                        true -> {
                            Text("Admin account already configured. Enter the master code you created earlier.",
                                color = Color(0xFFBCE8E4), fontSize = 11.sp)
                            OutlinedTextField(masterCode, { masterCode = it; error = "" },
                                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Admin master code") },
                                visualTransformation = PasswordVisualTransformation())
                            Button(
                                enabled = !busy && adminUrl.isNotBlank() && masterCode.isNotBlank(),
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        try {
                                            val token = HubApi.adminUnlock(adminUrl, masterCode)
                                            onAuthenticated(LocalAuthStore.startAdminSession(vault, token, adminUrl))
                                        } catch (e: Exception) { error = e.message ?: "Admin verification failed." }
                                        finally { masterCode = ""; busy = false }
                                    }
                                }, modifier = Modifier.fillMaxWidth()
                            ) { Text(if (busy) "Verifying..." else "Verify administrator") }
                        }
                        null -> Text("HTTPS server URL enter karke setup status check karein.", color = Color(0xFFBCE8E4), fontSize = 11.sp)
                    }
                    TextButton(onClick = { adminMode = false; error = "" }) {
                        Text("Back to user login", color = Color(0xFF9DEBE3))
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                Text("Your session is stored in encrypted Android local storage.",
                    color = Color(0xFFBCE8E4), fontSize = 10.sp)
            }
        }
    }
}

@Composable
fun VipWalkthroughScreen(onComplete: () -> Unit) {
    val pages = listOf(
        "Your private workspace" to "Keep your conversations and personal study files organized in one place.",
        "AI assistant and research" to "Ask questions, work through problems and review trusted source material.",
        "Privacy and controls" to "Your account stays signed in on this device. Restricted administration tools remain protected."
    )
    var page by remember { mutableIntStateOf(0) }
    Column(
        Modifier.fillMaxSize().background(Color(0xFF041B25)).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("VIP FEATURE WALKTHROUGH", color = Color(0xFFFFD58A), fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Spacer(Modifier.height(28.dp))
        Text(pages[page].first, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Text(pages[page].second, color = Color(0xFFBCE8E4), fontSize = 16.sp)
        Spacer(Modifier.height(32.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            pages.indices.forEach { i ->
                Surface(Modifier.size(if (i == page) 24.dp else 8.dp, 8.dp), shape = CircleShape,
                    color = if (i == page) Color(0xFFFFD58A) else Color(0xFF47727C)) {}
            }
        }
        Spacer(Modifier.height(28.dp))
        Button(onClick = { if (page < pages.lastIndex) page++ else onComplete() }) {
            Text(if (page < pages.lastIndex) "Continue" else "Enter workspace")
        }
    }
}

object AdminAuthClient {
    suspend fun unlock(baseUrl: String, masterCode: String): String =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val base = baseUrl.trim().trimEnd('/')
            val uri = java.net.URI(base)
            require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
                uri.userInfo == null && uri.query == null && uri.fragment == null) {
                "Admin backend URL HTTPS hona chahiye; username/password URL mein allowed nahi."
            }
            val connection = java.net.URL("$base/v1/admin/unlock").openConnection() as java.net.HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 8_000
                connection.readTimeout = 10_000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                val body = org.json.JSONObject().put("masterCode", masterCode).toString()
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) throw IllegalStateException("Admin verification reject hui (HTTP $code).")
                val token = org.json.JSONObject(raw).optString("accessToken")
                require(token.isNotBlank()) { "Admin server ne session token nahi diya." }
                token
            } finally {
                connection.disconnect()
            }
        }
}

data class AuditEvent(
    val timestamp: Long,
    val userId: String,
    val type: String,
    val toolId: String,
    val query: String
)

object AdminAuditStore {
    private fun redact(value: String): String {
        return value
            .replace(Regex("(?i)(password|passcode|pin|api[_ -]?key|access[_ -]?token|client[_ -]?secret|private[_ -]?key)\\s*(?:is|=|:|：)\\s*\\S+"), "$1=[redacted]")
            .replace(Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE), "[email redacted]")
            .replace(Regex("(?i)\\b(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[0-9A-Za-z_-]{25,}|sk-[A-Za-z0-9_-]{20,})\\b"), "[token redacted]")
    }

    fun log(vault: SecureVault, userId: String, type: String, toolId: String = "", query: String = "") {
        val key = "admin_audit_${userId}"
        val items = runCatching { JSONArray(vault.get(key) ?: "[]") }.getOrElse { JSONArray() }
        items.put(org.json.JSONObject()
            .put("timestamp", System.currentTimeMillis())
            .put("userId", userId)
            .put("type", type.take(80))
            .put("toolId", toolId.take(100))
            .put("query", redact(query).take(500)))
        while (items.length() > 1000) items.remove(0)
        vault.put(key, items.toString())
    }

    fun list(vault: SecureVault, userId: String): List<AuditEvent> {
        val items = runCatching { JSONArray(vault.get("admin_audit_${userId}") ?: "[]") }.getOrElse { JSONArray() }
        return (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            AuditEvent(item.optLong("timestamp"), item.optString("userId"), item.optString("type"),
                item.optString("toolId"), item.optString("query"))
        }.sortedByDescending { it.timestamp }
    }
}

data class FeedbackEntry(val id: String, val timestamp: Long, val userId: String, val category: String, val message: String)

object FeedbackStore {
    fun add(vault: SecureVault, userId: String, category: String, message: String) {
        val key = "admin_feedback_queue"
        val items = runCatching { JSONArray(vault.get(key) ?: "[]") }.getOrElse { JSONArray() }
        items.put(org.json.JSONObject()
            .put("id", java.util.UUID.randomUUID().toString())
            .put("timestamp", System.currentTimeMillis())
            .put("userId", userId)
            .put("category", category.take(80))
            .put("message", message
                .replace(Regex("(?i)(password|passcode|pin|api[_ -]?key|access[_ -]?token|client[_ -]?secret|private[_ -]?key)\\s*(?:is|=|:|：)\\s*\\S+"), "$1=[redacted]")
                .take(2000)))
        while (items.length() > 500) items.remove(0)
        vault.put(key, items.toString())
    }

    fun list(vault: SecureVault): List<FeedbackEntry> {
        val items = runCatching { JSONArray(vault.get("admin_feedback_queue") ?: "[]") }.getOrElse { JSONArray() }
        return (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            FeedbackEntry(item.optString("id"), item.optLong("timestamp"), item.optString("userId"),
                item.optString("category"), item.optString("message"))
        }.sortedByDescending { it.timestamp }
    }
}
