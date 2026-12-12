package com.shahzad.intelligentai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private data class AdminAiMessage(val role: String, val text: String)

private fun adminAiSpeechLocale(text: String): Locale {
    val sindhiLetters = Regex("[ٻڄڏڳڱٽٿڦڻڙ]")
    return when {
        text.any { it in 'ऀ'..'ॿ' } -> Locale("hi", "IN")
        sindhiLetters.containsMatchIn(text) -> Locale("sd", "PK")
        text.any { it in '؀'..'ۿ' } -> Locale("ur", "PK")
        else -> {
            val romanUrduHints = listOf("hai", "hain", "aap", "kaise", "kya", "mein", "mera", "meri", "kar", "karo", "nahi", "theek", "acha", "shukriya")
            if (romanUrduHints.any { Regex("\\b$it\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) }) Locale("ur", "PK")
            else Locale.US
        }
    }
}

@Composable
fun AdminPersonalAiScreen(vault: SecureVault, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf("") }
    var unlocked by remember { mutableStateOf(false) }
    var sessionActive by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var ttsReady by remember { mutableStateOf(false) }
    var pendingSpeechText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var permissionGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var voiceStatus by remember { mutableStateOf("PIN unlock ke baad voice session start hogi.") }
    var availableTtsVoices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var selectedTtsVoiceName by remember { mutableStateOf(vault.get("admin_ai_tts_voice").orEmpty()) }
    var autoLanguageVoice by remember { mutableStateOf(vault.get("admin_ai_tts_auto") != "false") }
    var voiceMenuExpanded by remember { mutableStateOf(false) }
    var pendingFeatureAction by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val voiceFeatureOptions = listOf(
        Triple("web_research", "Web Research", listOf("web research", "internet research")),
        Triple("wallpapers", "VIP Wallpapers", listOf("wallpaper", "wallpapers")),
        Triple("statuses", "Statuses", listOf("statuses", "status feature")),
        Triple("app_builder", "App Builder", listOf("app builder")),
        Triple("chat_ai_tools", "Chat AI Tools", listOf("chat ai tools", "ai chat tools"))
    )
    val messages = remember { mutableStateListOf<AdminAiMessage>() }

    fun loadMemory() {
        if (messages.isNotEmpty()) return
        runCatching {
            val stored = JSONArray(vault.get("admin_personal_ai_memory") ?: "[]")
            for (i in 0 until stored.length()) {
                val item = stored.optJSONObject(i) ?: continue
                val role = item.optString("role")
                val text = item.optString("text")
                if (role in setOf("admin", "assistant") && text.isNotBlank()) messages.add(AdminAiMessage(role, text))
            }
        }
    }

    fun saveMemory() {
        val json = JSONArray()
        messages.takeLast(24).forEach { item ->
            json.put(JSONObject().put("role", item.role).put("text", item.text.take(4000)))
        }
        vault.put("admin_personal_ai_memory", json.toString())
    }

    val recognizer = remember(context) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) null
        else if (Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
    }
    val tts = remember(context) {
        lateinit var engine: TextToSpeech
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val installed = runCatching { engine.voices?.toList().orEmpty().sortedWith(compareBy<Voice>({ it.locale.displayName }, { it.name })) }.getOrDefault(emptyList())
                availableTtsVoices = installed
                ttsReady = true
                val saved = installed.firstOrNull { it.name == selectedTtsVoiceName }
                if (saved != null) engine.voice = saved
                voiceStatus = if (installed.isNotEmpty()) "Android TTS ready: ${installed.size} installed voices detected." else "TTS ready, lekin engine ne voice list provide nahi ki."
            } else voiceStatus = "Android Text-to-Speech service available nahi."
        }
        engine
    }
    val startListeningAgain = remember { mutableStateOf<() -> Unit>({}) }
    val processSpeech = remember { mutableStateOf<(String) -> Unit>({}) }

    val startListening = {
        if (sessionActive && permissionGranted && !busy && !speaking) {
            val engine = recognizer
            if (engine == null) {
                voiceStatus = "Speech recognition service available nahi. Android Speech Services check karein."
            } else {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    // Do not force Urdu: let the installed recognizer use its language detection/default multilingual behaviour.
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                runCatching {
                    engine.startListening(intent)
                    listening = true
                    voiceStatus = "Sun raha hoon… Aap bol sakte hain."
                }.onFailure {
                    listening = false
                    voiceStatus = "Mic start nahi hua: ${it.message?.take(120) ?: "Android speech service error"}. Resume Voice dabayein aur phone ki Speech Services check karein."
                    sessionActive = false
                }
            }
        }
    }
    startListeningAgain.value = startListening

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionGranted = granted
        if (granted) {
            sessionActive = true
            voiceStatus = "Microphone permission mil gayi."
        } else {
            voiceStatus = "Hands-free voice ke liye microphone permission zaroori hai."
        }
    }

    processSpeech.value = { spoken ->
        val question = spoken.trim()
        if (question.isNotBlank() && sessionActive && !busy) {
            listening = false
            busy = true
            messages.add(AdminAiMessage("admin", question))
            saveMemory()
            scope.launch {
                try {
                    val normalizedCommand = question.lowercase(Locale.ROOT)
                        .replace(Regex("[^a-z0-9 ]"), " ")
                        .replace(Regex("\\s+"), " ").trim()
                    val pending = pendingFeatureAction
                    val confirmationPhrase = pending?.let {
                        "confirm ${it.first.replace("_", " ")} ${if (it.second) "on" else "off"}"
                    }
                    val requestedFeature = voiceFeatureOptions.firstOrNull { feature ->
                        feature.third.any { alias -> normalizedCommand.contains(alias) }
                    }
                    val wantsOff = listOf("turn off", "disable", " off", "band karo", "band kar do").any {
                        normalizedCommand.contains(it)
                    } || normalizedCommand.endsWith("off")
                    val wantsOn = listOf("turn on", "enable", " on", "chalu karo", "start").any {
                        normalizedCommand.contains(it)
                    } || normalizedCommand.endsWith("on")
                    val localCommand = when {
                        pending != null && normalizedCommand in setOf("cancel", "cancel action", "cancel karo") -> {
                            pendingFeatureAction = null
                            "Theek hai. Pending feature change cancel kar di."
                        }
                        pending != null && normalizedCommand == confirmationPhrase -> {
                            pendingFeatureAction = null
                            val adminToken = vault.get("session_admin_token").orEmpty()
                            if (adminToken.isBlank()) {
                                "Admin session available nahi. Login dobara karein; feature change execute nahi hui."
                            } else {
                                val baseUrl = vault.backendBaseUrl()
                                val current = HubApi.adminConfig(baseUrl, adminToken)
                                if (current.optBoolean("hasUndeployedChanges", false)) {
                                    "Admin Panel mein pehle se unsaved ya undeployed changes hain. Safety ke liye voice command ne unhein deploy nahi kiya. Pehle existing draft review karein."
                                } else {
                                    val features = JSONObject(current.optJSONObject("features")?.toString() ?: "{}")
                                    features.put(pending.first, pending.second)
                                    val payload = JSONObject()
                                        .put("toolsMasterEnabled", current.optBoolean("toolsMasterEnabled", false))
                                        .put("features", features)
                                        .put("tools", JSONObject(current.optJSONObject("tools")?.toString() ?: "{}"))
                                    HubApi.updateAdminConfig(baseUrl, adminToken, payload)
                                    val draft = HubApi.adminConfig(baseUrl, adminToken)
                                    val draftValue = draft.optJSONObject("features")?.optBoolean(pending.first, !pending.second)
                                    if (draftValue != pending.second) {
                                        error("Server ne requested feature draft value confirm nahi ki.")
                                    }
                                    if (draft.optBoolean("hasUndeployedChanges", false)) {
                                        HubApi.deployAdminConfig(baseUrl, adminToken)
                                    }
                                    val finalConfig = HubApi.adminConfig(baseUrl, adminToken)
                                    val finalValue = finalConfig.optJSONObject("features")?.optBoolean(pending.first, !pending.second)
                                    if (finalConfig.optBoolean("hasUndeployedChanges", false) || finalValue != pending.second) {
                                        "${voiceFeatureOptions.first { it.first == pending.first }.second} ka deployment server ne confirm nahi kiya. Isay Active nahi keh sakta."
                                    } else {
                                        val auditResult = runCatching {
                                            HubApi.sendAudit(baseUrl, adminToken, "", "admin_voice_feature_toggle",
                                                pending.first, if (pending.second) "enabled" else "disabled", "admin-voice")
                                        }
                                        if (auditResult.isSuccess) {
                                            "${voiceFeatureOptions.first { it.first == pending.first }.second} successfully ${if (pending.second) "ON" else "OFF"} ho gaya. Change sab users par apply hui aur audit record save hua."
                                        } else {
                                            "${voiceFeatureOptions.first { it.first == pending.first }.second} change deploy ho gayi, lekin audit record confirm nahi hua. Admin audit log check karna zaroori hai."
                                        }
                                    }
                                }
                            }
                        }
                        pending != null -> {
                            "Feature change abhi pending hai. Confirm ke liye '$confirmationPhrase' bolein, ya 'cancel' bolein."
                        }
                        requestedFeature != null && (wantsOff || wantsOn) -> {
                            val enabled = wantsOn && !wantsOff
                            pendingFeatureAction = requestedFeature.first to enabled
                            "Aap ${requestedFeature.second} ko ${if (enabled) "ON" else "OFF"} karna chahte hain. Yeh setting sab users ko affect karegi. Confirm karne ke liye 'confirm ${requestedFeature.first.replace("_", " ")} ${if (enabled) "on" else "off"}' bolein. Cancel ke liye 'cancel' bolein."
                        }
                        normalizedCommand in setOf("ai status", "gemini status", "api status") ->
                            "Gemini API status: ${vault.entryStatus("agent_key")}. Primary model: ${vault.get("agent_model")?.takeIf { it.isNotBlank() } ?: "Default model"}. Personal memory: encrypted on this device."
                        normalizedCommand in setOf(
                            "hi", "hello", "hey", "salam", "assalamualaikum",
                            "kya haal hai", "kaise ho", "kaise hain", "kaisay ho",
                            "hi how are you", "hello how are you", "hey how are you",
                            "how are you", "how are you doing", "haye kaise ho",
                            "hi kaise ho", "hello kaise ho", "salam kaise ho"
                        ) ->
                            "Main theek hoon aur aapki madad ke liye tayyar hoon. Aap sunayein, kya haal hai?"
                        normalizedCommand.contains("summary") || normalizedCommand.contains("report") ||
                            normalizedCommand.contains("kitne users") || normalizedCommand.contains("app stats") ||
                            normalizedCommand.contains("aaj ki report") || normalizedCommand.contains("aaj ki summary") -> {
                            val adminToken = vault.get("session_admin_token").orEmpty()
                            if (adminToken.isBlank()) {
                                "Admin server session available nahi. Login dobara karke summary request karein."
                            } else {
                                val analytics = HubApi.adminAnalytics(vault.backendBaseUrl(), adminToken)
                                "App ka aggregate usage summary (server timestamp: ${analytics.optString("generatedAt", "unavailable")}): " +
                                    "Text messages ${analytics.optInt("textMessages")}, media uploads ${analytics.optInt("mediaUploads")}, " +
                                    "statuses ${analytics.optInt("statuses")}, AI tool uses ${analytics.optInt("aiToolUses")}, " +
                                    "active users in last 24 hours ${analytics.optInt("activeVipIds24h")}. " +
                                    "Yeh aggregate counts hain; private chat content read nahi kiya gaya. API error breakdown is report mein available nahi."
                            }
                        }
                        normalizedCommand in setOf("stop listening", "voice band karo", "bas karo", "session band karo") -> {
                            sessionActive = false
                            "Theek hai. Voice session band kar di hai."
                        }
                        else -> null
                    }
                    val answer = localCommand ?: run {
                        val history = messages.takeLast(4).joinToString("\n") { "${it.role}: ${it.text.take(350)}" }
                        val prompt = """
You are the private Admin Personal AI inside Shahzad premium. Speak naturally and helpfully.
Address the administrator respectfully. Automatically detect the administrator's current language on every turn. Reply in the SAME language and same script the administrator used (Sindhi in Sindhi, Urdu in Urdu, English in English, Roman Urdu in Roman Urdu). Never force Roman Urdu. If a phrase is ambiguous, use the language of the latest complete utterance. Be genuinely warm, relaxed, kind and conversational, like a trusted friendly companion; adapt respectful wording naturally without pretending to be human or claiming a real family relationship.
You may answer normal questions, explain school/general knowledge, tell original stories, and help with app administration.
Never claim you performed an action unless an authorized app command actually performed it.
Do not invent app statistics. Only report operational data explicitly provided to you.
Do not request or reveal API keys, passwords, tokens, or private user conversations.
User private messages and files are not available to you by default. Never imply that you have read them.
Keep spoken answers concise and conversational.
Recent private assistant conversation (only this Admin AI's local conversation):
$history
Administrator says: $question
""".trimIndent()
                        val savedGeminiKey = vault.get("agent_key").orEmpty()
                        val gatewayBaseUrl = vault.backendBaseUrl()
                        val gatewayToken = vault.get("session_access_token").orEmpty()
                        val hasManagedAiSession = gatewayBaseUrl.isNotBlank() && gatewayToken.isNotBlank()
                        // Search only the administrator's current question. Private chat history is never sent to public search.
                        val researchEnabled = vault.get("agent_internet_enabled") != "false" &&
                            PublicResearchIntent.shouldSearchPublicly(question)
                        val research = if (researchEnabled) {
                            HybridResearchEngine.research(question, vault, allowOnlineSearch = true)
                        } else null
                        val sourceBlock = research?.onlineSources.orEmpty().takeIf { it.isNotEmpty() }?.let { sources ->
                            buildString {
                                appendLine()
                                appendLine("Sources used:")
                                sources.forEachIndexed { index, source ->
                                    appendLine("[W" + (index + 1) + "] " + source.title + ": " + source.location)
                                    appendLine(source.excerpt.take(500))
                                }
                            }
                        }.orEmpty()
                        val researchNote = if (researchEnabled && research?.onlineSources.isNullOrEmpty()) {
                            "\n\nLive web research was attempted, but no relevant readable website page could be verified."
                        } else ""
                        // GeminiClient adds the verified evidence exactly once; do not duplicate
                        // the full research context in the administrator prompt.
                        val researchPrompt = prompt
                        if (savedGeminiKey.isBlank() && !hasManagedAiSession) {
                            if (researchEnabled && research != null) {
                                BrainAnswerPipeline.answerFromSources(question, research.onlineSources, "") +
                                    sourceBlock + researchNote
                            } else {
                                MathQuestionSolver.solve(prompt, "")
                                    ?: GeneralKnowledgeEngine.answer(prompt, "")
                                    ?: "Admin AI ke liye AI provider configure karein, ya Internet research ON karein."
                            }
                        } else {
                            GeminiClient.ask(
                                apiKey = savedGeminiKey,
                                model = vault.get("agent_model").orEmpty().ifBlank { "gemini-3.5-flash-lite" },
                                prompt = researchPrompt,
                                responseLanguage = "",
                                gatewayBaseUrl = gatewayBaseUrl,
                                gatewayToken = gatewayToken,
                                allowPublicWebFallback = false,
                                retrievedSources = research?.onlineSources.orEmpty(),
                                preferRetrievedSources = researchEnabled,
                                retrievedSourceLimit = AdvancedResearchPolicy.maxSources("Normal"),
                                connectTimeoutMs = 12_000,
                                readTimeoutMs = 30_000,
                                backupModels = listOf("agent_backup_model_1", "agent_backup_model_2", "agent_backup_model_3")
                                    .mapNotNull { vault.get(it)?.takeIf(String::isNotBlank) }
                            ) + sourceBlock + researchNote
                        }
                    }
                    messages.add(AdminAiMessage("assistant", answer))
                    saveMemory()
                    if (sessionActive) {
                        pendingSpeechText = answer
                        voiceStatus = if (ttsReady) "Voice response tayyar ho raha hai…" else "AI jawab tayyar hai; Android voice engine initialize ho raha hai…"
                    }
                } catch (failure: Exception) {
                    val safeMessage = failure.message?.take(220) ?: "AI filhal jawab nahi de saka."
                    messages.add(AdminAiMessage("assistant", safeMessage))
                    saveMemory()
                    voiceStatus = "AI response error. Dobara sawal kar sakte hain."
                    if (sessionActive) scope.launch { delay(800); startListeningAgain.value() }
                } finally {
                    busy = false
                }
            }
        }
    }

    DisposableEffect(recognizer, tts) {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() { voiceStatus = "Aapki baat sun raha hoon…" }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false; voiceStatus = "Aapki baat samajh raha hoon…" }
            override fun onError(error: Int) {
                listening = false
                voiceStatus = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Phone ka mic aur microphone permission check karein."
                    SpeechRecognizer.ERROR_CLIENT -> "Speech request cancel hui. Resume Voice dabakar dobara start karein."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission nahi mili. App permissions mein Microphone allow karein."
                    SpeechRecognizer.ERROR_NETWORK -> "Speech recognition network unavailable hai."
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network timeout hua."
                    SpeechRecognizer.ERROR_NO_MATCH -> "Awaaz samajh nahi aayi. Dobara saaf boliye."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service busy hai; dobara koshish hogi."
                    SpeechRecognizer.ERROR_SERVER -> "Android speech server ne request fail ki."
                    SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "Android speech service disconnect ho gayi."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Awaaz detect nahi hui. Dobara boliye."
                    SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "Speech service ne requests limit kar di. Thori dair baad Resume Voice dabayein."
                    else -> "Speech recognition error ($error). Phone ki Speech Services check karein."
                }
                val retryDelay = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> 650L
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 800L
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER,
                    SpeechRecognizer.ERROR_SERVER_DISCONNECTED, SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1800L
                    SpeechRecognizer.ERROR_NETWORK -> 2400L
                    else -> null
                }
                if (sessionActive && retryDelay != null) {
                    scope.launch {
                        delay(retryDelay)
                        startListeningAgain.value()
                    }
                } else if (sessionActive) {
                    sessionActive = false
                }
            }
            override fun onResults(results: Bundle?) {
                listening = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spoken.isNullOrBlank()) processSpeech.value(spoken)
                else if (sessionActive) scope.launch { delay(500); startListeningAgain.value() }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose {
            sessionActive = false
            runCatching { recognizer?.cancel() }
            recognizer?.destroy()
            runCatching { tts.stop() }
            tts.shutdown()
        }
    }

    DisposableEffect(sessionActive) {
        val window = (context as? Activity)?.window
        if (sessionActive) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    LaunchedEffect(ttsReady, pendingSpeechText, sessionActive) {
        val textToSpeak = pendingSpeechText
        if (ttsReady && sessionActive && textToSpeak.isNotBlank()) {
            pendingSpeechText = ""
            val utteranceId = "admin-ai-${System.currentTimeMillis()}"
            val preferredLocale = adminAiSpeechLocale(textToSpeak)
            val selectedVoice = if (autoLanguageVoice) {
                availableTtsVoices.firstOrNull { it.locale.language.equals(preferredLocale.language, true) }
                    ?: availableTtsVoices.firstOrNull { it.locale.language.equals("en", true) }
                    ?: availableTtsVoices.firstOrNull()
            } else {
                availableTtsVoices.firstOrNull { it.name == selectedTtsVoiceName }
                    ?: availableTtsVoices.firstOrNull()
            }
            if (selectedVoice != null) {
                runCatching { tts.voice = selectedVoice }
                voiceStatus = "Speaking with ${selectedVoice.locale.displayName} • ${selectedVoice.name}"
            } else {
                val languageStatus = runCatching { tts.setLanguage(preferredLocale) }
                    .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (languageStatus < TextToSpeech.LANG_AVAILABLE) {
                    tts.setLanguage(if (preferredLocale.language == "sd") Locale("ur", "PK") else Locale.US)
                    voiceStatus = "Selected language voice unavailable; using installed fallback voice."
                } else {
                    voiceStatus = "Speaking in ${preferredLocale.displayName}."
                }
            }
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) { speaking = true }
                override fun onDone(id: String?) {
                    speaking = false
                    if (sessionActive) scope.launch { delay(450); startListeningAgain.value() }
                }
                override fun onError(id: String?) {
                    speaking = false
                    voiceStatus = "Speech playback failed. Check the phone's Text-to-Speech voice data."
                    if (sessionActive) scope.launch { delay(700); startListeningAgain.value() }
                }
            })
            val result = tts.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (result == TextToSpeech.ERROR) {
                speaking = false
                voiceStatus = "Android TTS could not start. Phone Settings mein supported Text-to-Speech voice install/select karein."
                if (sessionActive) scope.launch { delay(700); startListeningAgain.value() }
            }
        }
    }

    LaunchedEffect(unlocked) {
        if (unlocked) loadMemory()
    }
    LaunchedEffect(unlocked, sessionActive, permissionGranted) {
        if (unlocked && sessionActive && permissionGranted) {
            delay(350)
            startListening()
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
            Column(Modifier.weight(1f)) {
                Text("PERSONAL ADMIN AI", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("Private voice assistant", style = MaterialTheme.typography.labelSmall)
            }
            if (unlocked) {
                IconButton(onClick = {
                    messages.clear()
                    vault.put("admin_personal_ai_memory", "[]")
                    voiceStatus = "Personal AI memory clear kar di gayi."
                }) { Icon(Icons.Default.DeleteOutline, contentDescription = "Clear personal AI memory") }
            }
        }
        if (!unlocked) {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Admin security check", fontWeight = FontWeight.Bold)
                    if (!vault.hasPin()) {
                        Text("Personal AI use karne se pehle Admin Panel → Security mein 4–8 digit PIN set karein.")
                    } else {
                        Text("Apna Admin PIN ek baar enter karein. Is screen ke active session mein dobara PIN nahi maanga jayega.")
                        OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) },
                            label = { Text("Admin PIN") }, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(onClick = {
                            if (vault.verifyPin(pin.toCharArray())) {
                                unlocked = true
                                pinError = ""
                                if (permissionGranted) sessionActive = true
                                else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                pin = ""
                                pinError = "PIN ghalat hai. Dobara check karein."
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Unlock Personal AI") }
                        if (pinError.isNotBlank()) Text(pinError, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        } else {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(voiceStatus, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
                            "On-device speech recognition available."
                        else "Speech recognition provider Android device ki setting ke mutabiq online service use kar sakta hai.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("VOICE LIBRARY", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    Text("${availableTtsVoices.size} installed voices detected on this phone. Languages and voice variants depend on the installed TTS engine.",
                        style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { voiceMenuExpanded = true }, modifier = Modifier.weight(1f)) {
                            Text(if (autoLanguageVoice) "Automatic language voice" else availableTtsVoices.firstOrNull { it.name == selectedTtsVoiceName }?.let { "${it.locale.displayName} • ${it.name}" } ?: "Choose installed voice")
                        }
                        DropdownMenu(expanded = voiceMenuExpanded, onDismissRequest = { voiceMenuExpanded = false }) {
                            DropdownMenuItem(text = { Text("Automatic language matching") }, onClick = {
                                autoLanguageVoice = true
                                vault.put("admin_ai_tts_auto", "true")
                                voiceMenuExpanded = false
                            })
                            availableTtsVoices.forEach { voice ->
                                DropdownMenuItem(
                                    text = { Text("${voice.locale.displayName} • ${voice.name}" + if (voice.isNetworkConnectionRequired) " • network" else " • local") },
                                    onClick = {
                                        selectedTtsVoiceName = voice.name
                                        autoLanguageVoice = false
                                        vault.put("admin_ai_tts_voice", voice.name)
                                        vault.put("admin_ai_tts_auto", "false")
                                        runCatching { tts.voice = voice }
                                        voiceMenuExpanded = false
                                    }
                                )
                            }
                        }
                        OutlinedButton(onClick = {
                            val previewVoice = if (autoLanguageVoice) availableTtsVoices.firstOrNull { it.locale.language == "en" } else availableTtsVoices.firstOrNull { it.name == selectedTtsVoiceName }
                            if (previewVoice != null) {
                                runCatching {
                                    tts.voice = previewVoice
                                    tts.speak("Hello! This is a preview of the selected voice.", TextToSpeech.QUEUE_FLUSH, null, "admin-ai-voice-preview")
                                }.onFailure { voiceStatus = "Voice preview unavailable." }
                            } else voiceStatus = "No installed voice is available to preview."
                        }) { Text("Preview") }
                    }
                    OutlinedButton(onClick = {
                        runCatching { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                            .onFailure { voiceStatus = "Android Text-to-Speech settings could not be opened." }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Manage phone voices") }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (sessionActive) {
                                sessionActive = false
                                listening = false
                                runCatching { recognizer?.cancel() }
                                runCatching { tts.stop() }
                                speaking = false
                                voiceStatus = "Voice session pause hai."
                            } else if (!permissionGranted) permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            else { sessionActive = true; voiceStatus = "Voice session resume ho rahi hai." }
                        }, modifier = Modifier.weight(1f)) {
                            Icon(if (sessionActive) Icons.Default.Stop else Icons.Default.Mic, contentDescription = null)
                            Spacer(Modifier.padding(2.dp))
                            Text(if (sessionActive) "Pause voice" else "Resume voice")
                        }
                        OutlinedButton(onClick = {
                            runCatching { tts.stop() }
                            speaking = false
                            voiceStatus = "Speech playback stop kar di."
                        }) {
                            Icon(Icons.Default.VolumeUp, contentDescription = null)
                        }
                    }
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(messages.takeLast(40)) { item ->
                    Card(shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(if (item.role == "admin") "Aap" else "Personal AI",
                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(3.dp))
                            Text(item.text)
                        }
                    }
                }
                if (busy) item { Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp))
                    Text(" Soch raha hoon…", style = MaterialTheme.typography.bodySmall)
                } }
            }
            Text(if (vault.has("agent_key")) "Gemini Active: is Admin AI ki recent conversation aur current sawal Google Gemini ko jawab banane ke liye bheje ja sakte hain. Users ke private chats/files include nahi hote." else "Gemini key Not Set: private conversation local offline knowledge tak limited rahegi; public web ko personal memory nahi bheji jayegi.",
                style = MaterialTheme.typography.labelSmall)
            Text("Admin AI memory encrypted on this device. User private chats are never included.",
                style = MaterialTheme.typography.labelSmall)
        }
    }
}
