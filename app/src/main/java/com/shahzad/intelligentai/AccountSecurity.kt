package com.shahzad.intelligentai

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

    fun applyServerCooldown(vault: SecureVault, delayMs: Long = BASE_DELAY_MS, now: Long = System.currentTimeMillis()) {
        vault.put(LOCK_UNTIL, (now + delayMs.coerceAtLeast(1_000L)).toString())
    }

    fun clear(vault: SecureVault) {
        vault.remove(FAILURE_COUNT)
        vault.remove(LOCK_UNTIL)
    }
}

internal fun isSessionTokenLocallyUnexpired(token: String, nowSeconds: Long = System.currentTimeMillis() / 1000L): Boolean =
    runCatching {
        val parts = token.split('.')
        require(parts.size == 3) { "Invalid JWT shape" }
        val payload = String(java.util.Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8)
        val expiry = JSONObject(payload).optLong("exp", 0L)
        expiry > nowSeconds
    }.getOrDefault(false)

object LocalAuthStore {
    private const val ITERATIONS = 210_000
    private const val KEY_BITS = 256

    fun restore(vault: SecureVault): AppSession? {
        if (vault.get("session_active") != "true") return null
        val id = vault.get("session_user_id").orEmpty()
        val name = vault.get("session_display_name").orEmpty()
        val role = if (vault.get("session_role") == "ADMIN") AppRole.ADMIN else AppRole.USER
        if (id.isBlank() || name.isBlank()) return null
        val token = if (role == AppRole.ADMIN) vault.get("session_admin_token") else vault.get("session_access_token")
        if (role == AppRole.ADMIN) {
            // Admin has a server-issued JWT; restore only while its signed token's
            // expiry claim is still in the future. The Worker verifies its signature
            // again before any privileged API operation.
            if (id != "admin" || token.isNullOrBlank() || !isSessionTokenLocallyUnexpired(token)) return null
        } else {
            if (!vault.has("account_${id}_password_hash")) return null
            if (!token.isNullOrBlank() && !isSessionTokenLocallyUnexpired(token)) return null
        }
        return AppSession(id, name, vault.get("session_photo_uri"), role, token)
    }

    fun register(vault: SecureVault, id: String, name: String, password: CharArray, photoUri: String?, gender: String = "Prefer not to say"): AppSession {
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
        vault.put("account_${id}_gender", gender)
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

    fun updateProfile(vault: SecureVault, id: String, name: String, photoUri: String?, gender: String): AppSession {
        require(id.isNotBlank()) { "Account ID missing." }
        val cleanName = name.trim()
        require(cleanName.length in 2..80) { "Name must contain 2–80 characters." }
        require(gender in setOf("Male", "Female", "Other / Non-binary", "Prefer not to say")) { "Select a valid gender." }
        val role = if (vault.get("session_role") == "ADMIN") AppRole.ADMIN else AppRole.USER
        if (role == AppRole.USER) {
            require(vault.get("session_user_id") == id && hasAccount(vault, id)) { "Only the signed-in account can be edited." }
            vault.put("account_${id}_name", cleanName)
            vault.put("account_${id}_gender", gender)
            vault.put("account_${id}_photo", photoUri.orEmpty())
        } else {
            require(id == "admin" && vault.get("session_user_id") == "admin") { "Admin session is not active." }
            vault.put("account_admin_gender", gender)
        }
        vault.put("session_display_name", cleanName)
        vault.put("session_photo_uri", photoUri.orEmpty())
        val token = if (role == AppRole.ADMIN) vault.get("session_admin_token") else vault.get("session_access_token")
        return AppSession(id, cleanName, photoUri, role, token)
    }

    fun verifyPassword(vault: SecureVault, id: String, password: CharArray): Boolean {
        return try {
            val saltText = vault.get("account_${id}_salt") ?: return false
            val expectedText = vault.get("account_${id}_password_hash") ?: return false
            val salt = android.util.Base64.decode(saltText, android.util.Base64.NO_WRAP)
            val expected = android.util.Base64.decode(expectedText, android.util.Base64.NO_WRAP)
            val actual = derive(password, salt)
            MessageDigest.isEqual(expected, actual)
        } catch (_: Exception) { false }
        finally { password.fill('\u0000') }
    }

    fun updatePasswordHash(vault: SecureVault, id: String, password: CharArray) {
        try {
            require(password.size in 8..128) { "New password must contain 8–128 characters." }
            require(hasAccount(vault, id)) { "Local account was not found." }
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val hash = derive(password, salt)
            val saved = vault.putEncryptedBatchSync(mapOf(
                "account_${id}_salt" to android.util.Base64.encodeToString(salt, android.util.Base64.NO_WRAP),
                "account_${id}_password_hash" to android.util.Base64.encodeToString(hash, android.util.Base64.NO_WRAP)
            ))
            check(saved) { "New local password could not be saved securely." }
        } finally { password.fill('\u0000') }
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
    var adminEntryTaps by remember { mutableIntStateOf(0) }
    var userId by remember { mutableStateOf("") }
    var userName by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("") }
    var genderMenuExpanded by remember { mutableStateOf(false) }
    var registrationPolicyAccepted by remember { mutableStateOf(false) }
    var showRegistrationPolicy by remember { mutableStateOf(false) }
    var registrationPolicyPages by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var registrationPolicyVersion by remember { mutableIntStateOf(0) }
    var registrationPolicyPage by remember { mutableIntStateOf(0) }
    var registrationPolicyLoading by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<String?>(null) }
    // Endpoint is internal app configuration, never a user/admin form field.
    val serverUrl = remember { vault.backendBaseUrl() }
    var masterCode by remember { mutableStateOf("") }
    var adminEmail by remember { mutableStateOf("") }
    var adminPassword by remember { mutableStateOf("") }
    var adminSetupToken by remember { mutableStateOf("") }
    var adminSetupConfigured by remember { mutableStateOf(false) }
    var adminLegacyConfigured by remember { mutableStateOf(false) }
    var legacyAdminCode by remember { mutableStateOf("") }
    var adminSetupChecked by remember { mutableStateOf(false) }
    var adminSetupStatusFailed by remember { mutableStateOf(false) }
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

    suspend fun loadRegistrationPolicy() {
        registrationPolicyLoading = true
        registrationPolicyAccepted = false
        registrationPolicyVersion = 0
        registrationPolicyPages = emptyList()
        error = ""
        runCatching { HubApi.publicPolicy(serverUrl, "") }
            .onSuccess { response ->
                val version = response.optInt("version", 0)
                val rows = response.optJSONArray("pages") ?: JSONArray()
                val fetched = (0 until rows.length()).mapNotNull { index ->
                    rows.optJSONObject(index)?.let { it.optString("title") to it.optString("content") }
                }.filter { it.first.isNotBlank() && it.second.isNotBlank() }
                registrationPolicyVersion = version
                registrationPolicyPages = fetched
                if (version < 1 || fetched.isEmpty()) {
                    registrationPolicyAccepted = false
                    error = "Admin ne abhi published policy available nahi karwai. Admin se policy publish karwayein; sample policy accept nahi ki jayegi."
                }
            }
            .onFailure {
                registrationPolicyAccepted = false
                error = "Privacy policy load nahi hui: ${it.message ?: "connection error"}"
            }
        registrationPolicyLoading = false
    }

    LaunchedEffect(registerMode) {
        if (registerMode) loadRegistrationPolicy()
        else {
            registrationPolicyAccepted = false
            showRegistrationPolicy = false
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        MarineWaterBackground(Modifier.fillMaxSize())
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp).heightIn(max = 740.dp),
            shape = RoundedCornerShape(32.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xD909202B)),
            elevation = CardDefaults.cardElevation(defaultElevation = 22.dp),
            border = BorderStroke(
                1.dp,
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(Color(0xFF8CEBDF), Color(0xFFD9BD82), Color(0xFF3CA6C2), Color(0xFF8CEBDF))
                )
            )
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.launcher_icon),
                    contentDescription = "Shahzad premium app icon",
                    modifier = Modifier.size(92.dp).clip(RoundedCornerShape(22.dp)).align(Alignment.CenterHorizontally)
                )
                Text("Welcome", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally).clickable { adminEntryTaps++; if (adminEntryTaps >= 7) { adminMode = true; adminEntryTaps = 0; error = ""; password = "" } })
                Text(
                    if (adminMode) "Administrator Access" else if (registerMode) "Create your account" else "Sign in to your workspace",
                    color = Color(0xFFBCE8E4), modifier = Modifier.align(Alignment.CenterHorizontally)
                )

                if (adminMode) {
                    LaunchedEffect(adminMode) {
                        if (adminMode) {
                            adminSetupChecked = false
                            adminSetupStatusFailed = false
                            runCatching { HubApi.adminSetupStatus(serverUrl) }
                                .onSuccess {
                                    adminSetupConfigured = it.optBoolean("configured", false)
                                    adminLegacyConfigured = it.optBoolean("legacyConfigured", false)
                                    adminSetupStatusFailed = false
                                }
                                .onFailure {
                                    adminSetupStatusFailed = true
                                    error = it.message ?: "Admin setup status check failed. Check your connection and retry."
                                }
                            adminSetupChecked = true
                        }
                    }
                    Text("Server-verified administrator access", color = Color(0xFFBCE8E4), fontSize = 11.sp)
                    if (!adminSetupChecked) {
                        CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    } else if (adminSetupStatusFailed) {
                        Text("Admin setup status could not be verified. Do not create another Admin or change the setup token until the server status is checked.",
                            color = Color(0xFFFFD58A), fontWeight = FontWeight.Bold)
                        Button(
                            enabled = !busy,
                            onClick = {
                                busy = true
                                adminSetupChecked = false
                                adminSetupStatusFailed = false
                                scope.launch {
                                    runCatching { HubApi.adminSetupStatus(serverUrl) }
                                        .onSuccess {
                                            adminSetupConfigured = it.optBoolean("configured", false)
                                            adminLegacyConfigured = it.optBoolean("legacyConfigured", false)
                                            error = ""
                                        }
                                        .onFailure { error = it.message ?: "Admin setup status check failed." }
                                        .also { result -> adminSetupStatusFailed = result.isFailure; adminSetupChecked = true; busy = false }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Retry Admin Status Check") }
                    } else if (!adminSetupConfigured) {
                        Text("First-time single Admin setup", color = Color(0xFFFFD58A), fontWeight = FontWeight.Bold)
                        if (adminLegacyConfigured) {
                            Text("Existing Admin setup detected. Enter the previous Admin Code once to migrate it to your new Gmail + custom code.",
                                color = Color(0xFFFFD58A), fontSize = 11.sp)
                            OutlinedTextField(legacyAdminCode, { legacyAdminCode = it.take(128); error = "" },
                                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Previous Admin Code (migration only)") },
                                visualTransformation = PasswordVisualTransformation())
                        }
                        OutlinedTextField(adminEmail, { adminEmail = it.trim().take(254); error = "" },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Admin Gmail address") })
                        OutlinedTextField(adminPassword, { adminPassword = it; error = "" },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Custom Admin password (not your Google/Gmail password; 10+ characters)") },
                            visualTransformation = PasswordVisualTransformation())
                        OutlinedTextField(masterCode, { masterCode = it.filter(Char::isLetterOrDigit).take(12); error = "" },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Your simple Admin Code (4–12 letters/digits)") },
                            visualTransformation = PasswordVisualTransformation())
                        OutlinedTextField(adminSetupToken, { adminSetupToken = it; error = "" },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("One-time Cloudflare setup authorization token") },
                            visualTransformation = PasswordVisualTransformation())
                        Text("Setup authorization token sirf pehli registration ke liye hai. Admin Code aap khud set karenge; baad mein unlock ke liye sirf woh code use hoga.",
                            color = Color(0xFFBCE8E4), fontSize = 10.sp)
                        Button(
                            enabled = !busy && adminEmail.endsWith("@gmail.com", ignoreCase = true) &&
                                adminPassword.length >= 10 && masterCode.length in 4..12 && adminSetupToken.isNotBlank() &&
                                (!adminLegacyConfigured || legacyAdminCode.isNotBlank()),
                            onClick = {
                                busy = true; error = ""
                                scope.launch {
                                    try {
                                        val result = HubApi.adminSetup(serverUrl, adminSetupToken, adminEmail, adminPassword, masterCode, legacyAdminCode)
                                        val token = result.getString("accessToken")
                                        adminSetupConfigured = true
                                        adminPassword = ""; adminSetupToken = ""; masterCode = ""; legacyAdminCode = ""
                                        onAuthenticated(LocalAuthStore.startAdminSession(vault, token, serverUrl))
                                    } catch (e: Exception) {
                                        error = e.message ?: "Admin setup failed."
                                        // A 409 means the server may already have locked registration.
                                        // Refresh status so the UI switches to Admin Code unlock instead of repeating setup.
                                        if (e is HubApiException && e.statusCode == 409) {
                                            runCatching { HubApi.adminSetupStatus(serverUrl) }
                                                .onSuccess {
                                                    adminSetupConfigured = it.optBoolean("configured", false)
                                                    adminLegacyConfigured = it.optBoolean("legacyConfigured", false)
                                                    adminSetupStatusFailed = false
                                                }
                                                .onFailure { adminSetupStatusFailed = true }
                                            adminSetupChecked = true
                                        }
                                    } finally {
                                        adminPassword = ""; adminSetupToken = ""; busy = false
                                    }
                                }
                            }, modifier = Modifier.fillMaxWidth()
                        ) { Text(if (busy) "Creating locked Admin..." else "Create the one permanent Admin") }
                    } else {
                        Text("Admin registration permanently locked", color = Color(0xFFFFD58A), fontWeight = FontWeight.Bold)
                        OutlinedTextField(masterCode, { masterCode = it.filter(Char::isLetterOrDigit).take(12); error = "" },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Your custom Admin Code") },
                            visualTransformation = PasswordVisualTransformation())
                        if (cooldownRemaining > 0L) Text(
                            "Too many incorrect attempts. Wait " + ((cooldownRemaining + 999L) / 1000L) + " seconds.",
                            color = Color(0xFFFFD58A), fontSize = 12.sp)
                        Button(enabled = !busy && masterCode.isNotBlank() && cooldownRemaining <= 0L, onClick = {
                            val remaining = AdminAttemptGuard.remainingMs(vault)
                            if (remaining > 0L) {
                                error = "Please wait before trying again."
                            } else {
                                busy = true; error = ""
                                scope.launch {
                                    try {
                                        val token = HubApi.adminUnlock(serverUrl, masterCode)
                                        AdminAttemptGuard.clear(vault); cooldownRemaining = 0L
                                        onAuthenticated(LocalAuthStore.startAdminSession(vault, token, serverUrl))
                                    } catch (e: Exception) {
                                        when {
                                            e is HubApiException && e.statusCode == 401 -> {
                                                val waitMs = AdminAttemptGuard.recordFailure(vault)
                                                cooldownRemaining = AdminAttemptGuard.remainingMs(vault)
                                                error = if (waitMs > 0L) "Too many incorrect attempts. Wait " + (waitMs / 1000L) + " seconds."
                                                    else e.message ?: "Admin verification failed."
                                            }
                                            e is HubApiException && e.statusCode == 429 -> {
                                                AdminAttemptGuard.applyServerCooldown(vault)
                                                cooldownRemaining = AdminAttemptGuard.remainingMs(vault)
                                                error = e.message ?: "Administrator access is temporarily locked."
                                            }
                                            else -> {
                                                error = e.message ?: "Admin verification failed. Check your connection and try again."
                                            }
                                        }
                                    } finally {
                                        masterCode = ""; busy = false
                                    }
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Verifying..." else "Unlock administrator") }
                    }
                    TextButton(onClick = {
                        adminMode = false; masterCode = ""; adminPassword = ""; adminSetupToken = ""; legacyAdminCode = ""; error = ""
                    }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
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
                        Box(Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { genderMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (gender.isBlank()) "Select gender (required)" else "Gender: $gender")
                            }
                            DropdownMenu(expanded = genderMenuExpanded, onDismissRequest = { genderMenuExpanded = false }) {
                                listOf("Male", "Female", "Other / Non-binary", "Prefer not to say").forEach { option ->
                                    DropdownMenuItem(text = { Text(option) }, onClick = { gender = option; genderMenuExpanded = false; error = "" })
                                }
                            }
                        }
                        OutlinedButton(onClick = { photoPicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(8.dp))
                            Text(if (photoUri == null) "Choose profile picture (optional)" else "Profile picture selected")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(checked = registrationPolicyAccepted, onCheckedChange = {
                                if (it && registrationPolicyPages.isEmpty()) {
                                    error = "Pehle Read Privacy Policy button se policy load aur review karein."
                                } else if (it) {
                                    showRegistrationPolicy = true
                                    registrationPolicyPage = 0
                                } else registrationPolicyAccepted = false
                                error = if (it && registrationPolicyPages.isEmpty()) error else ""
                            })
                            Text("I have read and understood the Privacy Policy and Admin access notice.", color = Color(0xFFEAF7F6), fontSize = 11.sp)
                        }
                        TextButton(onClick = {
                            showRegistrationPolicy = true
                            registrationPolicyPage = 0
                            if (registrationPolicyPages.isEmpty() && !registrationPolicyLoading) {
                                scope.launch { loadRegistrationPolicy() }
                            }
                        }, modifier = Modifier.align(Alignment.Start)) {
                            Text("Read Privacy Policy & Admin Notice", color = Color(0xFFFFD58A), fontSize = 12.sp)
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
                            if (registerMode && !registrationPolicyAccepted) {
                                error = "Account banane se pehle Privacy Policy parh kar checkbox tick karein."
                            } else if (registerMode && gender !in setOf("Male", "Female", "Other / Non-binary", "Prefer not to say")) {
                                error = "Signup ke liye gender option select karein."
                            } else if (userId.length != 7 || password.length < 8) {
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
                                                val publicKey = withContext(Dispatchers.Default) { MessageCrypto.ensureKeyPair(vault, userId) }
                                                val displayName = userName.ifBlank {
                                                    vault.get("account_" + userId + "_name").orEmpty().ifBlank { "User" }
                                                }
                                                val backup = withContext(Dispatchers.Default) { MessageCrypto.createPasswordEncryptedBackup(vault, userId, password.toCharArray()) }
                                                centralToken = HubApi.register(serverUrl, userId, displayName, password, publicKey, gender, registrationPolicyVersion, backup)
                                                if (!hasLocalAccount) LocalAuthStore.register(vault, userId, userName, password.toCharArray(), photoUri, gender)
                                            } else {
                                                val loginResponse = HubApi.loginAccount(serverUrl, userId, password)
                                                centralToken = loginResponse.getString("accessToken")
                                                val remoteUser = loginResponse.optJSONObject("user") ?: JSONObject()
                                                vault.put("account_${userId}_gender", remoteUser.optString("gender").ifBlank { "Prefer not to say" })
                                                val remoteDisplayName = remoteUser.optString("displayName").ifBlank { "User" }
                                                vault.put("account_${userId}_name", remoteDisplayName)
                                                val remotePublicKey = remoteUser.optString("publicKey")
                                                val backupResponse = HubApi.getKeyBackup(serverUrl, centralToken)
                                                val backup = backupResponse.optJSONObject("backup") ?: loginResponse.optJSONObject("privateKeyBackup")
                                                val localPublicKey = vault.get("hub_rsa_public_" + userId)
                                                val localPrivateExists = vault.has("hub_rsa_private_" + userId)
                                                if (!localPrivateExists) {
                                                    require(backup != null) {
                                                        "Is account ka encrypted chat-key backup server par nahi mila. Original device par key backup verify karna zaroori hai."
                                                    }
                                                    val restored = MessageCrypto.restorePasswordEncryptedBackup(vault, userId, password.toCharArray(), backup)
                                                    require(restored == remotePublicKey) { "Server public key aur encrypted key backup match nahi karte." }
                                                } else {
                                                    require(localPublicKey == remotePublicKey) {
                                                        "Is device ki existing private chat key server account se match nahi karti. Safety ke liye local key overwrite nahi ki gayi; original device/key backup verify karein."
                                                    }
                                                    if (backup == null) {
                                                        val newBackup = MessageCrypto.createPasswordEncryptedBackup(vault, userId, password.toCharArray())
                                                        HubApi.saveKeyBackup(serverUrl, centralToken, newBackup)
                                                    }
                                                }
                                                if (hasLocalAccount) {
                                                    val localPasswordMatches = withContext(Dispatchers.Default) {
                                                        LocalAuthStore.verifyPassword(vault, userId, password.toCharArray())
                                                    }
                                                    if (!localPasswordMatches) {
                                                        // The server has already verified the new password. Refresh the
                                                        // local verifier so password changes made on another device recover cleanly.
                                                        withContext(Dispatchers.Default) {
                                                            LocalAuthStore.updatePasswordHash(vault, userId, password.toCharArray())
                                                        }
                                                    }
                                                    withContext(Dispatchers.Default) {
                                                        LocalAuthStore.login(vault, userId, password.toCharArray())
                                                    }
                                                } else LocalAuthStore.register(vault, userId, remoteDisplayName, password.toCharArray(), photoUri, remoteUser.optString("gender").ifBlank { "Prefer not to say" })
                                            }
                                        } else {
                                            require(hasLocalAccount || registerMode) {
                                                "Is device par account nahi mila. Online account service is build mein configured nahi hai."
                                            }
                                            if (registerMode) {
                                                require(!hasLocalAccount) { "Yeh ID is device par pehle se registered hai. Login karein." }
                                                LocalAuthStore.register(vault, userId, userName, password.toCharArray(), photoUri, gender)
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
                    TextButton(onClick = { registerMode = !registerMode; error = ""; password = ""; registrationPolicyAccepted = false }) {
                        Text(if (registerMode) "Already registered? Login" else "New user? Create account", color = Color(0xFF9DEBE3))
                    }

                }
                if (showRegistrationPolicy) {
                    val page = registrationPolicyPages.getOrNull(registrationPolicyPage)
                    AlertDialog(
                        onDismissRequest = { showRegistrationPolicy = false },
                        title = { Text("Privacy Policy • Page ${registrationPolicyPage + 1} of ${registrationPolicyPages.size}") },
                        text = {
                            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (registrationPolicyLoading) CircularProgressIndicator()
                                else if (page != null) {
                                    Text(page.first, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFFFFD58A))
                                    Text(page.second, color = Color(0xFFEAF7F6), fontSize = 13.sp)
                                    Text("Policy version: ${registrationPolicyVersion}", color = Color(0xFF9DEBE3), fontSize = 10.sp)
                                } else Text("Policy pages unavailable. Check your connection and try again.")
                            }
                        },
                        confirmButton = {
                            TextButton(enabled = !registrationPolicyLoading && registrationPolicyPage < registrationPolicyPages.lastIndex,
                                onClick = { registrationPolicyPage++ }) { Text("Next page") }
                            TextButton(enabled = !registrationPolicyLoading && registrationPolicyPages.isNotEmpty() && registrationPolicyPage == registrationPolicyPages.lastIndex,
                                onClick = { registrationPolicyAccepted = true; showRegistrationPolicy = false }) { Text("I have read all pages") }
                        },
                        dismissButton = {
                            Row {
                                TextButton(enabled = registrationPolicyPage > 0, onClick = { registrationPolicyPage-- }) { Text("Previous") }
                                TextButton(onClick = { showRegistrationPolicy = false }) { Text("Close") }
                            }
                        }
                    )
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
                val body = org.json.JSONObject().put("adminCode", masterCode).toString()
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
