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

object AdminAttemptGuard {
    private const val FAILURE_COUNT = "admin_lock_failures"
    private const val LOCK_UNTIL = "admin_lock_until"
    private const val MAX_PER_STAGE = 7
    private const val BASE_DELAY_MS = 30_000L

    fun remainingMs(vault: SecureVault, now: Long = System.currentTimeMillis()): Long =
        (vault.get(LOCK_UNTIL)?.toLongOrNull() ?: 0L).minus(now).coerceAtLeast(0L)

    fun recordFailure(vault: SecureVault, now: Long = System.currentTimeMillis()): Long {
        val failures = (vault.get(FAILURE_COUNT)?.toIntOrNull() ?: 0) + 1
        vault.put(FAILURE_COUNT, failures.toString())
        if (failures % MAX_PER_STAGE != 0) return 0L
        val stage = (failures / MAX_PER_STAGE - 1).coerceAtMost(10)
        val delayMs = BASE_DELAY_MS * (1L shl stage)
        vault.put(LOCK_UNTIL, (now + delayMs).toString())
        return delayMs
    }

    fun clear(vault: SecureVault) {
        vault.remove(FAILURE_COUNT)
        vault.remove(LOCK_UNTIL)
    }
}

object LocalOwnerAccess {
    private const val ITERATIONS = 210_000
    private const val SALT_KEY = "local_owner_salt"
    private const val HASH_KEY = "local_owner_hash"
    private const val ENABLED_KEY = "local_owner_enabled"

    fun isEnabled(vault: SecureVault): Boolean = vault.get(ENABLED_KEY) == "true"
    fun isConfigured(vault: SecureVault): Boolean = vault.has(SALT_KEY) && vault.has(HASH_KEY)

    fun setEnabled(vault: SecureVault, enabled: Boolean) {
        vault.put(ENABLED_KEY, enabled.toString())
    }

    fun create(vault: SecureVault, first: CharArray, confirm: CharArray) {
        try {
            require(first.size >= 8) { "Local admin code kam az kam 8 characters ka hona chahiye." }
            require(MessageDigest.isEqual(first.concatToString().toByteArray(), confirm.concatToString().toByteArray())) {
                "Dono codes match nahi karte."
            }
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val spec = PBEKeySpec(first, salt, ITERATIONS, 256)
            val hash = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
                finally { spec.clearPassword() }
            vault.put(SALT_KEY, android.util.Base64.encodeToString(salt, android.util.Base64.NO_WRAP))
            vault.put(HASH_KEY, android.util.Base64.encodeToString(hash, android.util.Base64.NO_WRAP))
            vault.put(ENABLED_KEY, "true")
        } finally {
            first.fill('\u0000')
            confirm.fill('\u0000')
        }
    }

    fun verify(vault: SecureVault, code: CharArray): Boolean {
        return try {
            val saltText = vault.get(SALT_KEY) ?: return false
            val hashText = vault.get(HASH_KEY) ?: return false
            val salt = android.util.Base64.decode(saltText, android.util.Base64.NO_WRAP)
            val expected = android.util.Base64.decode(hashText, android.util.Base64.NO_WRAP)
            val spec = PBEKeySpec(code, salt, ITERATIONS, 256)
            val actual = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
                finally { spec.clearPassword() }
            MessageDigest.isEqual(expected, actual)
        } catch (_: Exception) { false }
        finally { code.fill('\u0000') }
    }
}

object LocalAuthStore {
    private const val ITERATIONS = 210_000
    private const val KEY_BITS = 256

    fun restore(vault: SecureVault): AppSession? {
        if (vault.get("session_active") != "true") return null
        val id = vault.get("session_user_id").orEmpty()
        val name = vault.get("session_display_name").orEmpty()
        val role = if (vault.get("session_role") == "ADMIN") AppRole.ADMIN else AppRole.USER
        if (id.isBlank() || name.isBlank()) return null
        val localAdminSession = role == AppRole.ADMIN && vault.get("session_local_admin") == "true"
        if (role == AppRole.ADMIN && !localAdminSession && vault.get("session_admin_token").isNullOrBlank()) return null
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

    fun startLocalAdminSession(vault: SecureVault): AppSession {
        vault.put("session_active", "true")
        vault.put("session_user_id", "local-owner")
        vault.put("session_display_name", "Administrator")
        vault.put("session_photo_uri", "")
        vault.put("session_role", "ADMIN")
        vault.put("session_local_admin", "true")
        vault.remove("session_admin_token")
        vault.remove("session_access_token")
        return AppSession("local-owner", "Administrator", null, AppRole.ADMIN, null)
    }

    fun logout(vault: SecureVault) {
        listOf("session_active", "session_user_id", "session_display_name", "session_photo_uri",
            "session_role", "session_admin_token", "session_access_token", "session_local_admin").forEach(vault::remove)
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
    // Endpoint is internal app configuration, never a user/admin form field.
    val serverUrl = remember { vault.get("hub_backend_url").orEmpty().trim().trimEnd('/') }
    var masterCode by remember { mutableStateOf("") }
    var useLocalAdmin by remember { mutableStateOf(LocalOwnerAccess.isEnabled(vault)) }
    var localCode by remember { mutableStateOf("") }
    var localConfirm by remember { mutableStateOf("") }
    var cooldownRemaining by remember { mutableLongStateOf(AdminAttemptGuard.remainingMs(vault)) }
    LaunchedEffect(cooldownRemaining) {
        while (cooldownRemaining > 0L) {
            kotlinx.coroutines.delay(1_000L)
            cooldownRemaining = AdminAttemptGuard.remainingMs(vault)
        }
    }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            photoUri = uri.toString()
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        MarineWaterBackground(Modifier.fillMaxSize())
        Card(
            modifier = Modifier.fillMaxWidth().padding(20.dp).heightIn(max = 720.dp),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xCC0C303A)),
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
                    if (adminMode) "Administrator Access" else if (registerMode) "Create your account" else "Sign in to your workspace",
                    color = Color(0xFFBCE8E4), modifier = Modifier.align(Alignment.CenterHorizontally)
                )

                if (adminMode) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Local Admin Access", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("Device-only code; online server features need separate authorization.",
                                color = Color(0xFFBCE8E4), fontSize = 10.sp)
                        }
                        Switch(checked = useLocalAdmin, onCheckedChange = { enabled ->
                            useLocalAdmin = enabled
                            LocalOwnerAccess.setEnabled(vault, enabled)
                            localCode = ""; localConfirm = ""; error = ""
                        })
                    }
                    if (useLocalAdmin) {
                        if (!LocalOwnerAccess.isConfigured(vault)) {
                            OutlinedTextField(localCode, { localCode = it; error = "" },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("Create local admin code (8+ characters)") },
                                visualTransformation = PasswordVisualTransformation())
                            OutlinedTextField(localConfirm, { localConfirm = it; error = "" },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("Confirm local admin code") },
                                visualTransformation = PasswordVisualTransformation())
                            Button(enabled = localCode.length >= 8 && localConfirm.isNotBlank(),
                                onClick = {
                                    try {
                                        LocalOwnerAccess.create(vault, localCode.toCharArray(), localConfirm.toCharArray())
                                        localCode = ""; localConfirm = ""
                                        error = "Local Admin Access enabled. Ab apne code se login karein."
                                    } catch (e: Exception) { error = e.message ?: "Local code setup failed." }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Save and enable local access") }
                        } else {
                            OutlinedTextField(localCode, { localCode = it; error = "" },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("Local administrator code") },
                                visualTransformation = PasswordVisualTransformation())
                            Button(enabled = localCode.isNotBlank(), onClick = {
                                val remaining = AdminAttemptGuard.remainingMs(vault)
                                if (remaining > 0L) {
                                    error = "Too many incorrect codes. Wait ${(remaining + 999L) / 1000L} seconds."
                                } else if (LocalOwnerAccess.verify(vault, localCode.toCharArray())) {
                                    AdminAttemptGuard.clear(vault)
                                    onAuthenticated(LocalAuthStore.startLocalAdminSession(vault))
                                } else {
                                    val waitMs = AdminAttemptGuard.recordFailure(vault)
                                    error = if (waitMs > 0L) "7 incorrect attempts. Access paused for ${waitMs / 1000L} seconds."
                                        else "Local admin code incorrect."
                                }
                                localCode = ""
                            }, modifier = Modifier.fillMaxWidth()) { Text("Unlock local administrator") }
                        }
                    } else {
                    OutlinedTextField(
                        value = masterCode,
                        onValueChange = { masterCode = it; error = "" },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Secret administrator code") },
                        visualTransformation = PasswordVisualTransformation()
                    )
                    if (cooldownRemaining > 0L) {
                        Text("Too many incorrect codes. Try again in ${(cooldownRemaining + 999L) / 1000L} seconds.",
                            color = Color(0xFFFFD58A), fontSize = 12.sp)
                    }
                    Button(
                        enabled = !busy && masterCode.isNotBlank() && cooldownRemaining <= 0L,
                        onClick = {
                            error = ""
                            cooldownRemaining = AdminAttemptGuard.remainingMs(vault)
                            if (cooldownRemaining > 0L) {
                                error = "Please wait before trying again."
                            } else if (serverUrl.isBlank()) {
                                error = "Admin server is not configured in this app build. The server address must be provisioned internally; no URL is entered here."
                            } else {
                                busy = true
                                scope.launch {
                                    try {
                                        val token = HubApi.adminUnlock(serverUrl, masterCode)
                                        AdminAttemptGuard.clear(vault)
                                        cooldownRemaining = 0L
                                        onAuthenticated(LocalAuthStore.startAdminSession(vault, token, serverUrl))
                                    } catch (e: Exception) {
                                        val waitMs = AdminAttemptGuard.recordFailure(vault)
                                        cooldownRemaining = AdminAttemptGuard.remainingMs(vault)
                                        error = if (waitMs > 0L) {
                                            "7 incorrect attempts. Access paused for ${waitMs / 1000L} seconds."
                                        } else {
                                            e.message ?: "Administrator verification failed."
                                        }
                                    } finally {
                                        masterCode = ""
                                        busy = false
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "Verifying..." else "Unlock administrator") }
                    }
                    TextButton(onClick = { adminMode = false; masterCode = ""; localCode = ""; localConfirm = ""; error = "" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Back to user login", color = Color(0xFF9DEBE3))
                    }
                } else {
                    OutlinedTextField(
                        value = userId,
                        onValueChange = { userId = it.filter(Char::isDigit).take(7); error = "" },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("7-digit User ID") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    if (registerMode) {
                        OutlinedTextField(userName, { userName = it.take(60); error = "" },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Full name") })
                        OutlinedButton(onClick = { photoPicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(8.dp))
                            Text(if (photoUri == null) "Choose profile picture (optional)" else "Profile picture selected")
                        }
                    }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; error = "" },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Password") }, visualTransformation = PasswordVisualTransformation()
                    )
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
                                        val hasLocalAccount = LocalAuthStore.hasAccount(vault, userId)
                                        var centralToken: String? = null
                                        if (serverUrl.isNotBlank()) {
                                            if (registerMode) {
                                                if (hasLocalAccount) LocalAuthStore.login(vault, userId, password.toCharArray())
                                                val publicKey = MessageCrypto.ensureKeyPair(vault, userId)
                                                val displayName = userName.ifBlank {
                                                    vault.get("account_" + userId + "_name").orEmpty().ifBlank { "User" }
                                                }
                                                centralToken = HubApi.register(serverUrl, userId, displayName, password, publicKey)
                                                val backup = MessageCrypto.createPasswordEncryptedBackup(vault, userId, password.toCharArray())
                                                HubApi.saveKeyBackup(serverUrl, centralToken, backup)
                                                if (!hasLocalAccount) LocalAuthStore.register(vault, userId, userName, password.toCharArray(), photoUri)
                                            } else {
                                                val loginResponse = HubApi.loginAccount(serverUrl, userId, password)
                                                centralToken = loginResponse.getString("accessToken")
                                                val remoteUser = loginResponse.optJSONObject("user") ?: JSONObject()
                                                val remotePublicKey = remoteUser.optString("publicKey")
                                                val backupResponse = HubApi.getKeyBackup(serverUrl, centralToken)
                                                val backup = backupResponse.optJSONObject("backup") ?: loginResponse.optJSONObject("privateKeyBackup")
                                                val localPublicKey = vault.get("hub_rsa_public_" + userId)
                                                val localPrivateExists = vault.has("hub_rsa_private_" + userId)
                                                if (!localPrivateExists || localPublicKey != remotePublicKey) {
                                                    require(backup != null) {
                                                        "Is account ka encrypted chat-key backup server par nahi mila. Pehle original phone par new version se login karke backup create karein."
                                                    }
                                                    val restored = MessageCrypto.restorePasswordEncryptedBackup(vault, userId, password.toCharArray(), backup)
                                                    require(restored == remotePublicKey) { "Server public key aur encrypted key backup match nahi karte." }
                                                } else if (backup == null) {
                                                    val newBackup = MessageCrypto.createPasswordEncryptedBackup(vault, userId, password.toCharArray())
                                                    HubApi.saveKeyBackup(serverUrl, centralToken, newBackup)
                                                }
                                                if (hasLocalAccount) LocalAuthStore.login(vault, userId, password.toCharArray())
                                                else LocalAuthStore.register(vault, userId, remoteUser.optString("displayName").ifBlank { "User" }, password.toCharArray(), photoUri)
                                            }
                                        } else {
                                            require(hasLocalAccount || registerMode) {
                                                "Is device par account nahi mila. Online account service is build mein configured nahi hai."
                                            }
                                            if (registerMode) {
                                                require(!hasLocalAccount) { "Yeh ID is device par pehle se registered hai. Login karein." }
                                                LocalAuthStore.register(vault, userId, userName, password.toCharArray(), photoUri)
                                            } else LocalAuthStore.login(vault, userId, password.toCharArray())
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
                    TextButton(onClick = { registerMode = !registerMode; error = ""; password = "" }) {
                        Text(if (registerMode) "Already registered? Login" else "New user? Create account", color = Color(0xFF9DEBE3))
                    }
                    HorizontalDivider(color = Color(0x5560CFC7))
                    TextButton(onClick = { adminMode = true; error = ""; password = "" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Administrator access", color = Color(0xFFFFD58A))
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
