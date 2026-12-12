package com.shahzad.intelligentai

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.core.content.ContextCompat
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.os.Bundle
import android.app.Activity
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.launch
import kotlinx.coroutines.async

private val Accent = Color(0xFFD9BD82) // champagne gold
private val Teal = Color(0xFF43B889) // emerald green
private val RoyalInk = Color(0xFF07151B)

class MainActivity : ComponentActivity() {
    private var notificationChatId by mutableStateOf<String?>(null)
    private var notificationSenderVipId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val vault = SecureVault(this)
        // Restore the last server-confirmed screenshot setting. Default is OFF so
        // Admin can capture setup/debug screenshots before the first config fetch.
        if (vault.get("global_screen_capture_lock") == "true") {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        notificationChatId = intent.getStringExtra(EXTRA_CHAT_ID)
        notificationSenderVipId = intent.getStringExtra(EXTRA_SENDER_VIP_ID)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "hub_messages",
                "Chat & Community Messages",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "New messages from Chat & Community"
                enableVibration(true)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build()
                )
                setShowBadge(true)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        setContent {
            ShahzadApp(vault, notificationChatId, notificationSenderVipId) {
                notificationChatId = null
                notificationSenderVipId = null
            }
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationChatId = intent.getStringExtra(EXTRA_CHAT_ID)
        notificationSenderVipId = intent.getStringExtra(EXTRA_SENDER_VIP_ID)
    }

    companion object {
        const val EXTRA_CHAT_ID = "shahzad.extra.CHAT_ID"
        const val EXTRA_SENDER_VIP_ID = "shahzad.extra.SENDER_VIP_ID"
    }
}

@Composable
private fun PremiumWelcomeSplash() {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF061923), Color(0xFF0C303A), Color(0xFF07151B)))
        ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator(color = Accent, strokeWidth = 3.dp, modifier = Modifier.size(42.dp))
            Text("Welcome to your Premium", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Restoring your secure workspace…", color = Color(0xFFBCE8E4), fontSize = 12.sp)
        }
    }
}

@Composable
private fun ShahzadApp(
    vault: SecureVault,
    notificationChatId: String? = null,
    notificationSenderVipId: String? = null,
    onNotificationChatOpened: () -> Unit = {}
) {
    var session by remember { mutableStateOf(LocalAuthStore.restore(vault)) }
    var showWelcomeSplash by remember { mutableStateOf(session != null) }
    var showWalkthrough by remember { mutableStateOf(false) }
    var dark by remember { mutableStateOf(true) }
    var page by remember { mutableStateOf(
        if (session != null || !notificationChatId.isNullOrBlank()) "Hub" else "Home"
    ) }
    var policyReturnPage by remember { mutableStateOf(if (notificationChatId.isNullOrBlank()) "Home" else "Hub") }
    var policyGateError by remember { mutableStateOf("") }
    var policyCheckAttempt by remember { mutableIntStateOf(0) }
    var settingsReturnPage by remember { mutableStateOf("Home") }
    var settingsReturnChatId by remember { mutableStateOf<String?>(null) }
    var languageStyle by remember { mutableStateOf(vault.get("language_style") ?: "Professional") }
    var wallpaperId by remember { mutableStateOf(vault.get("vip_wallpaper_selected_${session?.userId}") ?: vault.get("vip_wallpaper_selected") ?: "ocean") }
    var wallpaperOverride by remember(session?.userId) { mutableStateOf(vault.get("vip_wallpaper_user_override_${session?.userId}") == "true") }
    var wallpapersEnabled by remember { mutableStateOf(vault.get("vip_wallpapers_enabled") != "false") }
    var unlocked by remember { mutableStateOf(!vault.pinEnabled() || !vault.hasPin()) }
    var decoyUnlocked by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = context as? Activity

    // Keep a signed-in workspace open on one Back press; child pages navigate to their parent.
    BackHandler(enabled = session != null && !showWelcomeSplash && !showWalkthrough && !decoyUnlocked) {
        when (page) {
            "HubPolicy", "PolicyChecking" -> Unit
            "Settings" -> page = settingsReturnPage
            "DriveLibrary" -> page = "Library"
            "Personal Settings" -> {
                page = settingsReturnPage
                if (settingsReturnPage != "Hub") settingsReturnChatId = null
            }
            "Hub" -> page = "Home"
            "Home", "Admin" -> Toast.makeText(context, "Workspace open hai. Exit ke liye Logout use karein.", Toast.LENGTH_SHORT).show()
            else -> page = if (session?.role == AppRole.ADMIN) "Admin" else "Home"
        }
    }

    fun openHub() {
        if (session == null) return
        // Signup collects and records the current published policy once.
        // Returning users must not be shown a second, separate policy gate.
        settingsReturnChatId = null
        page = "Hub"
    }

    fun openPersonalSettings(chatId: String? = null) {
        settingsReturnPage = page
        settingsReturnChatId = chatId
        page = "Personal Settings"
    }

    LaunchedEffect(showWelcomeSplash) {
        if (showWelcomeSplash) {
            kotlinx.coroutines.delay(2_000L)
            showWelcomeSplash = false
        }
    }
    LaunchedEffect(session?.userId, session?.accessToken, policyCheckAttempt) {
        val active = session ?: return@LaunchedEffect
        val token = active.accessToken ?: vault.get("session_access_token").orEmpty()
        if (token.isNotBlank()) {
            // Validate restored credentials with the isolated Worker. Admin policy
            // read is an authenticated, non-mutating Admin-only endpoint; user policy
            // status also confirms the user token and current consent requirement.
            runCatching {
                if (active.role == AppRole.ADMIN) HubApi.adminPolicy(vault.backendBaseUrl(), token)
                else HubApi.policyStatus(vault.backendBaseUrl(), token)
            }
                .onSuccess { status ->
                    policyGateError = ""
                    if (active.role == AppRole.USER && status.optBoolean("requiresAcceptance", false) && page != "HubPolicy") {
                        if (page != "PolicyChecking") policyReturnPage = page
                        page = "HubPolicy"
                    } else if (page == "PolicyChecking") {
                        page = policyReturnPage
                    }
                }
                .onFailure { failure ->
                    if ((failure as? HubApiException)?.statusCode == 401) {
                        LocalAuthStore.logout(vault)
                        session = null
                        showWelcomeSplash = false
                        unlocked = true
                        page = "Home"
                    } else {
                        if (page != "PolicyChecking") policyReturnPage = page
                        policyGateError = failure.message ?: "Policy status could not be verified. Check your connection and retry."
                        page = "PolicyChecking"
                    }
                }
        }
        if (!notificationChatId.isNullOrBlank() && page != "PolicyChecking") page = "Hub"
    }
    LaunchedEffect(session?.userId, session?.accessToken, wallpapersEnabled, wallpaperOverride) {
        if (decoyUnlocked) return@LaunchedEffect
        val active = session
        val token = active?.accessToken ?: vault.get("session_access_token")
        if (active != null && !token.isNullOrBlank()) {
            val backendUrl = vault.backendBaseUrl()
            runCatching { HubApi.features(backendUrl, token) }
                .onSuccess {
                    wallpapersEnabled = it.optJSONObject("features")?.optBoolean("wallpapers", true) ?: true
                    vault.put("vip_wallpapers_enabled", wallpapersEnabled.toString())
                }
            runCatching { HubApi.publicUiConfig(backendUrl, token) }
                .onSuccess { uiConfig ->
                    val globalScreenshotEnabled = uiConfig.optBoolean("screenshotProtectionEnabled", false)
                    vault.put("global_screen_capture_lock", globalScreenshotEnabled.toString())
                    val effectiveScreenshotProtection = globalScreenshotEnabled
                    if (!globalScreenshotEnabled) vault.put("screen_capture_lock", "false")
                    activity?.window?.let { window ->
                        if (effectiveScreenshotProtection) {
                            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }
                    }
                }
            val overrideKey = "vip_wallpaper_user_override_${active.userId}"
            val selectedKey = "vip_wallpaper_selected_${active.userId}"
            if (vault.get(overrideKey) == null && vault.get("vip_wallpaper_user_override") == "true") {
                vault.put(overrideKey, "true")
                vault.get("vip_wallpaper_selected")?.takeIf { it.isNotBlank() }?.let { vault.put(selectedKey, it) }
                vault.put("vip_wallpaper_user_override", "migrated")
                wallpaperOverride = true
            }
            if (vault.get(overrideKey) != "true" && !wallpaperOverride && wallpapersEnabled) {
                // The app background is shared by every screen. Refresh the shared
                // catalog periodically so newly uploaded Admin wallpapers enter the
                // non-AI rotation automatically for every user without a personal override.
                while (true) {
                    runCatching { HubApi.wallpaperCatalog(backendUrl, token) }
                        .onSuccess { catalog ->
                            val shared = catalog.optJSONArray("wallpapers") ?: JSONArray()
                            val sharedIds = (0 until shared.length()).mapNotNull { index ->
                                shared.optJSONObject(index)?.optString("id")?.takeIf { it.startsWith("shared_") }
                            }
                            val candidates = listOf("ocean") + vipWallpapers.map { it.id } + sharedIds
                            val historyKey = "global_wallpaper_history_${active.userId}"
                            val history = runCatching { JSONArray(vault.get(historyKey) ?: "[]") }.getOrElse { JSONArray() }
                            val recent = (0 until history.length()).map { history.optString(it) }
                            val preferredId = catalog.optString("defaultWallpaperId").takeIf { it.startsWith("shared_") }
                            val selected = GlobalWallpaperRotation.chooseCandidate(candidates, recent, System.currentTimeMillis(), preferredId = preferredId)
                            if (selected != null) {
                                wallpaperId = selected
                                vault.put(selectedKey, selected)
                                vault.put("vip_wallpaper_selected", selected)
                                val nextHistory = JSONArray()
                                (recent + selected).takeLast(4).forEach(nextHistory::put)
                                vault.put(historyKey, nextHistory.toString())
                            }
                        }
                    kotlinx.coroutines.delay(15L * 60L * 1000L)
                    if (session?.userId != active.userId || vault.get(overrideKey) == "true" || wallpaperOverride) break
                }
            }
        }
    }
    val colors = if (dark) darkColorScheme(
        primary = Accent, secondary = Teal, background = Color(0xFF041B25),
        surface = Color(0xCC0C303A), surfaceVariant = Color(0xCC17434A),
        onBackground = Color(0xFFF5EBDD), onSurface = Color(0xFFF5EBDD),
        onSurfaceVariant = Color(0xFFB9D7D5)
    ) else lightColorScheme(primary = Color(0xFF176E72), secondary = Color(0xFF177A80),
        background = Color(0xFFEAF7F6), surface = Color(0xDDFBFFFF))
    MaterialTheme(colorScheme = colors, typography = typographyForStyle(languageStyle)) {
        when {
            session == null -> AuthGatewayScreen(vault) { authenticated ->
                session = authenticated
                showWelcomeSplash = true
                showWalkthrough = false
                unlocked = true
                page = "Hub"
            }
            showWelcomeSplash -> PremiumWelcomeSplash()
            showWalkthrough -> VipWalkthroughScreen {
                session?.let { LocalAuthStore.completeWalkthrough(vault, it.userId) }
                showWalkthrough = false
            }
            decoyUnlocked -> DecoyWorkspaceScreen(vault.get("decoy_workspace_style") ?: "sample") {
                decoyUnlocked = false
                unlocked = false
            }
            !unlocked && vault.pinEnabled() && session?.role == AppRole.USER -> PinGate(vault) { result ->
                when (result) {
                    PinUnlockResult.MAIN -> unlocked = true
                    PinUnlockResult.DECOY -> decoyUnlocked = true
                    PinUnlockResult.INVALID -> Unit
                }
            }
            else -> {
                val current = session!!
                val isAdmin = current.role == AppRole.ADMIN
                Scaffold(
                    containerColor = Color.Transparent,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (page !in setOf("Hub", "HubPolicy", "PolicyChecking", "Personal Settings", "Chat")) PremiumBottomNavigation(selectedPage = page, isAdmin = isAdmin, onSelect = { selected ->
                            if (!isAdmin && selected in setOf("Explore", "More", "Tools")) {
                                scope.launch { snackbarHostState.showSnackbar("This feature is available to the administrator only.") }
                            } else {
                                page = selected
                            }
                        })
                    }
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        VipWallpaperBackground(Modifier.fillMaxSize(), wallpaperId, vault)
                        Column(Modifier.fillMaxSize()) {
                            if (page !in setOf("Hub", "HubPolicy", "PolicyChecking", "Personal Settings", "Chat")) TopBar(
                                vault = vault,
                                dark = dark,
                                toggleTheme = { dark = !dark },
                                settings = { settingsReturnPage = page; page = "Settings" },
                                archive = { page = "Archive" },
                                displayName = current.displayName,
                                userId = current.userId,
                                userPhotoUri = current.photoUri,
                                isAdmin = isAdmin,
                                onHub = { openHub() },
                                wallpapers = { page = "Wallpapers" },
                                onLogout = { LocalAuthStore.logout(vault); session = null; unlocked = true; page = "Home" },
                                onLanguageChanged = {
                                    if (it == "Language Style") page = "Language Style"
                                    else LanguageToolEngine.setActiveLanguage(vault, it)
                                }
                            )
                            when (page) {
                                "Admin" -> if (isAdmin) VaultScreen(vault) else RestrictedFeatureNotice("Admin")
                                
                                "Settings" -> if (isAdmin) VaultScreen(vault) else RestrictedFeatureNotice("API Vault")
                                "Personal Settings" -> PersonalSettingsScreen(
                                    vault = vault,
                                    userId = current.userId,
                                    displayName = current.displayName,
                                    photoUri = current.photoUri,
                                    gender = vault.get(if (isAdmin) "account_admin_gender" else "account_${current.userId}_gender").orEmpty().ifBlank { "Prefer not to say" },
                                    accessToken = current.accessToken ?: vault.get(if (isAdmin) "session_admin_token" else "session_access_token").orEmpty(),
                                    isAdmin = isAdmin,
                                    dark = dark,
                                    onToggleTheme = { dark = !dark },
                                    onBack = {
                                        page = settingsReturnPage
                                        if (settingsReturnPage != "Hub") settingsReturnChatId = null
                                    },
                                    onProfileUpdated = { updated -> session = updated }
                                )
                                
                                "Language Style" -> LanguageStyleScreen(vault) { languageStyle = it }
                                "Explore" -> RestrictedFeatureNotice("Research is handled by the AI Agent in the background.")
                                "Archive" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                                    Text("CHAT HISTORY", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Accent)
                                    PrivateArchiveCard(vault, current.userId)
                                }
                                "Library" -> LibraryWorkspaceScreen(
                                    isAdmin = isAdmin,
                                    onOpenStudyFiles = { page = "DriveLibrary" },
                                    onOpenArchive = { page = "Archive" },
                                    onOpenPersonalSettings = { openPersonalSettings() },
                                    onOpenApiVault = { settingsReturnPage = page; page = "Settings" }
                                )
                                "DriveLibrary" -> Column(
                                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text("SAVED STUDY FILES", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Accent)
                                    DriveLibraryCard(vault)
                                }
                                "PolicyChecking" -> Column(
                                    Modifier.fillMaxSize().padding(24.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Policy verification required", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Accent)
                                    Spacer(Modifier.height(10.dp))
                                    Text(policyGateError.ifBlank { "Checking the latest policy status…" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(16.dp))
                                    Button(onClick = { policyGateError = ""; policyCheckAttempt++ }) {
                                        Text("Retry policy check")
                                    }
                                    TextButton(onClick = {
                                        LocalAuthStore.logout(vault)
                                        session = null
                                        showWelcomeSplash = false
                                        unlocked = true
                                        page = "Home"
                                    }) { Text("Sign out") }
                                }
                                "HubPolicy" -> PolicyConsentScreen(
                                    baseUrl = vault.backendBaseUrl(),
                                    token = current.accessToken ?: vault.get("session_access_token").orEmpty(),
                                    onBack = { LocalAuthStore.logout(vault); session = null; unlocked = true; page = "Home" },
                                    onAgree = { page = policyReturnPage }
                                )
                                "Hub" -> EncryptedHubScreen(vault, current.userId, current.accessToken ?: vault.get("session_access_token"),
                                    onBack = { page = "Home" }, initialChatId = notificationChatId ?: settingsReturnChatId,
                                    initialSenderVipId = notificationSenderVipId,
                                    onNotificationChatOpened = {
                                        onNotificationChatOpened()
                                        settingsReturnChatId = null
                                    },
                                    onOpenPersonalSettings = { chatId -> openPersonalSettings(chatId) },
                                    onOpenHistory = { page = "Archive" })
                                "Wallpapers" -> VipWallpaperPickerScreen(
                                    wallpaperId, wallpapersEnabled, isAdmin, vault,
                                    if (isAdmin) vault.get("session_admin_token").orEmpty() else (current.accessToken ?: vault.get("session_access_token").orEmpty()),
                                    personalOverride = vault.get("vip_wallpaper_user_override_${current.userId}") == "true",
                                    onUseAdminDefault = {
                                        vault.put("vip_wallpaper_user_override_${current.userId}", "false")
                                        wallpaperOverride = false
                                    }
                                ) { selected ->
                                    wallpaperId = selected
                                    vault.put("vip_wallpaper_selected", selected)
                                    vault.put("vip_wallpaper_selected_${current.userId}", selected)
                                    vault.put("vip_wallpaper_user_override_${current.userId}", "true")
                                    wallpaperOverride = true
                                }
                                else -> PremiumHomeDashboard(
                                    onTools = {
                                        if (isAdmin) page = "More"
                                        else scope.launch { snackbarHostState.showSnackbar("Tools Hub is available to the administrator only.") }
                                    },
                                    onExplore = { openHub() },
                                    onLibrary = { page = "Library" },
                                    onHistory = { page = "Archive" },
                                    onSettings = { settingsReturnPage = page; page = "Settings" },
                                    userName = current.displayName,
                                    userId = current.userId,
                                    userPhotoUri = current.photoUri,
                                    userGender = vault.get("account_${current.userId}_gender").orEmpty()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryWorkspaceScreen(
    isAdmin: Boolean,
    onOpenStudyFiles: () -> Unit,
    onOpenArchive: () -> Unit,
    onOpenPersonalSettings: () -> Unit,
    onOpenApiVault: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("LIBRARY & SETTINGS", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Accent)
        Text(
            "Har section par tap karein; uska apna alag screen khulega.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LibraryDestinationCard("📚", "Saved Study Files", "PDF, notes aur indexed documents", onOpenStudyFiles)
        LibraryDestinationCard("💬", "Saved Conversations", "Private chat history aur archive", onOpenArchive)
        LibraryDestinationCard("⚙", "Personal Settings", "Profile, appearance aur preferences", onOpenPersonalSettings)
        if (isAdmin) LibraryDestinationCard("🔐", "API Vault & Admin Settings", "AI provider keys aur protected configuration", onOpenApiVault)
    }
}

@Composable
private fun LibraryDestinationCard(
    icon: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 25.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", fontSize = 24.sp, color = Accent)
        }
    }
}

@Composable
private fun TopBar(
    vault: SecureVault,
    dark: Boolean,
    toggleTheme: () -> Unit,
    settings: () -> Unit,
    archive: () -> Unit,
    displayName: String,
    userId: String,
    userPhotoUri: String?,
    isAdmin: Boolean,
    onHub: () -> Unit,
    wallpapers: () -> Unit,
    onLogout: () -> Unit,
    onLanguageChanged: (String) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var languageExpanded by remember { mutableStateOf(false) }
    val language = LanguagePreferencePolicy.effectiveLanguage(vault).ifBlank { "Roman Urdu" }
    Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(
            model = userPhotoUri?.takeIf { it.isNotBlank() } ?: R.drawable.profile_avatar,
            contentDescription = "Profile photo",
            modifier = Modifier.size(40.dp).clip(CircleShape).border(1.5.dp, Accent, CircleShape).clickable(onClick = settings),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(displayName, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Accent, maxLines = 1)
            Text(if (isAdmin) "Administrator" else "Member workspace", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            TextButton(onClick = { languageExpanded = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(if (language.equals("Roman Urdu", true)) "UR-R" else language.take(3).uppercase(),
                    color = Color(0xFF9DEBE3), fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
            DropdownMenu(expanded = languageExpanded, onDismissRequest = { languageExpanded = false }) {
                listOf("Roman Urdu", "English", "Urdu", "Hindi").forEach { target ->
                    DropdownMenuItem(text = { Text(target) }, onClick = {
                        languageExpanded = false
                        onLanguageChanged(target)
                    })
                }
            }
        }
        IconButton(onClick = toggleTheme) {
            Icon(if (dark) Icons.Default.LightMode else Icons.Default.DarkMode, "Switch theme", tint = Accent)
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Default.MoreVert, "More options", tint = MaterialTheme.colorScheme.onSurface)
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(text = { Text("Chat & Community") }, leadingIcon = { Icon(Icons.Default.Chat, null) },
                    onClick = { menuExpanded = false; onHub() })
                DropdownMenuItem(text = { Text("Language Style") }, leadingIcon = { Icon(Icons.Default.TextFields, null) },
                    onClick = { menuExpanded = false; onLanguageChanged("Language Style") })
                DropdownMenuItem(text = { Text("Chat History") }, leadingIcon = { Icon(Icons.Default.History, null) },
                    onClick = { menuExpanded = false; archive() })
                DropdownMenuItem(text = { Text("VIP Wallpapers") }, leadingIcon = { Icon(Icons.Default.Palette, null) },
                    onClick = { menuExpanded = false; wallpapers() })
                if (isAdmin) {
                    DropdownMenuItem(text = { Text("Admin Panel") }, leadingIcon = { Icon(Icons.Default.Settings, null) },
                        onClick = { menuExpanded = false; settings() })
                }
                DropdownMenuItem(text = { Text("Logout") }, leadingIcon = { Icon(Icons.Default.Logout, null) },
                    onClick = { menuExpanded = false; onLogout() })
            }
        }
    }
}


internal fun readBoundedAttachment(context: android.content.Context, uri: Uri, maxBytes: Int): ByteArray {
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IllegalStateException("Selected file read nahi ho saki.")
    input.use { stream ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            total += count
            require(total <= maxBytes) { "Attachment maximum ${maxBytes / (1024 * 1024)} MB honi chahiye." }
            output.write(buffer, 0, count)
        }
        require(total > 0) { "Selected file khaali hai." }
        return output.toByteArray()
    }
}

@Composable
private fun VaultScreen(vault: SecureVault) {
    var backendUrl by remember { mutableStateOf(vault.backendBaseUrl()) }
    val adminToken = vault.get("session_admin_token").orEmpty()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("ADMIN PANEL", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Accent)
        Text(
            "Sirf do admin sections: API Settings aur User Conversations.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp
        )
        AdminControlCenterCard(vault, backendUrl, adminToken)
        AdminBackendSettingsCard(
            vault,
            adminToken,
            initialEndpoint = backendUrl,
            onEndpointSaved = { backendUrl = it }
        )
    }
}

@Composable
private fun PrivateArchiveCard(vault: SecureVault, userId: String = "admin") {
    var code by remember { mutableStateOf("") }
    var unlocked by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var selectedChat by remember { mutableStateOf<List<ChatMessage>?>(null) }
    var messages by remember(userId) { mutableStateOf(emptyList<ChatMessage>()) }
    val hasCode = vault.has("archive_lock_code")
    val scope = rememberCoroutineScope()
    LaunchedEffect(refresh, unlocked, userId) {
        messages = if (unlocked) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ChatHistoryStore.load(vault, userId) }
        } else emptyList()
    }
    val sessions = remember(messages) {
        val groups = mutableListOf<MutableList<ChatMessage>>()
        messages.forEach { entry ->
            if (entry.role == "user" || groups.isEmpty()) groups.add(mutableListOf())
            groups.last().add(entry)
        }
        groups.map { it.toList() }.filter { it.isNotEmpty() }.reversed()
    }
    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Private Chat Archive", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Accent)
            Text("Encrypted local chat history • har conversation date aur time ke saath", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!unlocked) {
                OutlinedTextField(
                    value = code, onValueChange = { code = it.take(32); message = "" },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (hasCode) "Archive code" else "Create archive code (4+ characters)") },
                    visualTransformation = PasswordVisualTransformation()
                )
                Button(onClick = {
                    if (code.length < 4) message = "Archive code kam az kam 4 characters ka ho."
                    else if (!hasCode) {
                        vault.put("archive_lock_code", code)
                        code = ""; message = "Archive code saved securely on this device."
                    } else if (vault.get("archive_lock_code") == code) {
                        unlocked = true; code = ""; message = ""
                    } else { code = ""; message = "Incorrect archive code." }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (hasCode) "Unlock archive" else "Set archive code") }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Saved conversations: ${sessions.size} • Messages: ${messages.size}", Modifier.weight(1f), color = Teal)
                    TextButton(onClick = { unlocked = false; selectedChat = null }) { Text("Lock") }
                }
                if (sessions.isEmpty()) Text("Abhi chat history empty hai.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sessions.forEachIndexed { index, session ->
                        val firstUser = session.firstOrNull { it.role == "user" }
                        val started = session.first().createdAt
                        val dateTime = java.text.SimpleDateFormat("dd MMM yyyy • hh:mm a", java.util.Locale.getDefault())
                            .format(java.util.Date(started))
                        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("Chat ${sessions.size - index}", fontWeight = FontWeight.Bold, color = Accent)
                                Text(dateTime, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(firstUser?.text.orEmpty().take(140), fontSize = 12.sp, maxLines = 2)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${session.size} messages", Modifier.weight(1f), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Button(onClick = { selectedChat = session }, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
                                        Text("Open")
                                    }
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = {
                    scope.launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ChatHistoryStore.clear(vault, userId) }
                        messages = emptyList()
                        refresh++
                        message = "Archive cleared."
                    }
                }) { Text("Clear saved history") }
            }
            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
        }
    }
    selectedChat?.let { session ->
        val started = java.text.SimpleDateFormat("dd MMM yyyy • hh:mm a", java.util.Locale.getDefault())
            .format(java.util.Date(session.first().createdAt))
        AlertDialog(
            onDismissRequest = { selectedChat = null },
            title = { Text("Chat • $started") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    session.forEach { entry ->
                        val stamp = java.text.SimpleDateFormat("dd MMM yyyy • hh:mm a", java.util.Locale.getDefault())
                            .format(java.util.Date(entry.createdAt))
                        Text(if (entry.role == "user") "YOU" else "Shahzad premium", color = if (entry.role == "user") Teal else Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(stamp, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(entry.text, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedChat = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun DriveLibraryCard(vault: SecureVault, canUpload: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var documents by remember { mutableStateOf(JSONArray()) }
    LaunchedEffect(refresh) {
        documents = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { JSONArray(vault.get("drive_docs") ?: "[]") }.getOrElse { JSONArray() }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty() && !importing) {
            importing = true
            result = ""
            scope.launch {
                try {
                    val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val saved = runCatching { JSONArray(vault.get("drive_docs") ?: "[]") }.getOrElse { JSONArray() }
                        var failed = 0
                        uris.forEach { uri ->
                            try {
                                runCatching {
                                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                                    if (cursor.moveToFirst()) cursor.getString(0) else null
                                } ?: uri.lastPathSegment ?: "Selected document"
                                val mime = context.contentResolver.getType(uri).orEmpty()
                                val id = System.currentTimeMillis().toString() + saved.length()
                                val chunkKeys = JSONArray()
                                val extractedText = runCatching {
                                    when {
                                        mime == "application/pdf" || name.endsWith(".pdf", true) -> {
                                            PDFBoxResourceLoader.init(context.applicationContext)
                                            val bytes = readBoundedAttachment(context, uri, 25 * 1024 * 1024)
                                            PDDocument.load(bytes).use { document ->
                                                PDFTextStripper().apply {
                                                    startPage = 1
                                                    endPage = minOf(document.numberOfPages, 100)
                                                }.getText(document).take(1_500_000)
                                            }
                                        }
                                        mime.startsWith("text/") || name.endsWith(".md", true) || name.endsWith(".txt", true) -> {
                                            context.contentResolver.openInputStream(uri)?.use { stream ->
                                                val out = java.io.ByteArrayOutputStream()
                                                val buffer = ByteArray(8192)
                                                var total = 0
                                                while (total < 1_500_000) {
                                                    val count = stream.read(buffer, 0, minOf(buffer.size, 1_500_000 - total))
                                                    if (count <= 0) break
                                                    out.write(buffer, 0, count)
                                                    total += count
                                                }
                                                out.toString(Charsets.UTF_8.name())
                                            }.orEmpty()
                                        }
                                        else -> ""
                                    }
                                }.getOrDefault("")
                                extractedText.chunked(3200).forEachIndexed { index, chunk ->
                                    val key = "drive_doc_${id}_chunk_${index}"
                                    vault.put(key, chunk)
                                    chunkKeys.put(key)
                                }
                                saved.put(JSONObject()
                                    .put("id", id)
                                    .put("name", name)
                                    .put("mime", mime)
                                    .put("uri", uri.toString())
                                    .put("extractedChars", extractedText.length)
                                    .put("extractionStatus", if (extractedText.isNotBlank()) "indexed" else "not_extracted")
                                    .put("chunks", chunkKeys))
                            } catch (_: Exception) {
                                failed++
                            }
                        }
                        vault.put("drive_docs", saved.toString())
                        Pair(uris.size - failed, failed)
                    }
                    refresh++
                    result = "${outcome.first} file(s) private library mein save ho gayi hain. Text-based PDFs aur notes ke searchable chunks device par index hue hain; scanned image-only PDFs ke liye OCR abhi supported nahi." +
                        if (outcome.second > 0) " ${outcome.second} file(s) import nahi ho sakin." else ""
                } catch (failure: Exception) {
                    result = failure.message ?: "Files import nahi ho sakin."
                } finally {
                    importing = false
                }
            }
        }
    }
    Card(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Cloud, null, tint = Accent)
                Spacer(Modifier.width(8.dp))
                Text("Google Drive & Study Files", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            Text("Google Drive ya device ke document provider se PDF, TXT aur Markdown files select karein. Access Android document picker ke zariye hota hai.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = {
                    if (canUpload) picker.launch(arrayOf("application/pdf", "text/plain", "text/markdown", "text/*"))
                    else android.widget.Toast.makeText(context, "Bulk file upload is available to the administrator only.", android.widget.Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(6.dp))
                Text("(+) Book / PDF Upload")
            }
            if (!canUpload) Text("Bulk uploads are restricted to the administrator. Your existing personal library remains available.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            Text(if (importing) "Importing and indexing files…" else "Saved files: ${documents.length()}",
                color = Teal, fontWeight = FontWeight.SemiBold)
            for (index in 0 until documents.length()) {
                val doc = documents.optJSONObject(index) ?: continue
                Text("• ${doc.optString("name")}  (${doc.optString("mime").ifBlank { "file" }})", fontSize = 12.sp)
            }
            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Saved notes mein search karein") })
            OutlinedButton(onClick = {
                val needle = query.trim()
                if (needle.isBlank()) result = "Search ke liye lafz enter karein."
                else if (!searching) {
                    searching = true
                    scope.launch {
                        val matches = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val found = mutableListOf<String>()
                            for (index in 0 until documents.length()) {
                                val doc = documents.optJSONObject(index) ?: continue
                                val keys = doc.optJSONArray("chunks") ?: JSONArray()
                                for (chunkIndex in 0 until keys.length()) {
                                    val key = keys.optString(chunkIndex)
                                    val chunk = vault.get(key).orEmpty()
                                    val at = chunk.indexOf(needle, ignoreCase = true)
                                    if (at >= 0) {
                                        found.add("${doc.optString("name")}: " + chunk.substring((at - 100).coerceAtLeast(0), (at + needle.length + 180).coerceAtMost(chunk.length)))
                                    }
                                }
                            }
                            found
                        }
                        result = if (matches.isEmpty()) "Yeh lafz indexed saved files mein nahi mila. Scanned image-only PDFs mein OCR text available nahi ho sakta." else matches.take(8).joinToString("\n\n")
                        searching = false
                    }
                }
            }, enabled = !searching && !importing, modifier = Modifier.fillMaxWidth()) {
                Text(if (searching) "Searching…" else "Search saved files")
            }
            if (result.isNotBlank()) Text(result, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun PinGate(vault: SecureVault, onUnlock: (PinUnlockResult) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.Lock, null, tint = Accent, modifier = Modifier.size(52.dp))
        Spacer(Modifier.height(16.dp))
        Text("Shahzad premium", fontWeight = FontWeight.Bold)
        Text("Enter your private PIN", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true)
        Button(onClick = {
            when (vault.verifyPinMode(pin.toCharArray())) {
                PinUnlockResult.MAIN -> { pin = ""; error = ""; onUnlock(PinUnlockResult.MAIN) }
                PinUnlockResult.DECOY -> { pin = ""; error = ""; onUnlock(PinUnlockResult.DECOY) }
                PinUnlockResult.INVALID -> { pin = ""; error = "Incorrect PIN. Try again." }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Unlock") }
        if (error.isNotBlank()) Text(ChatAnswerSanitizer.clean(error), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp, color = Accent, modifier = Modifier.padding(bottom = 8.dp))
}
@Composable
private fun StatusPill(label: String, active: Boolean) {
    Surface(color = if (active) Teal.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 10.sp, color = if (active) Teal else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
