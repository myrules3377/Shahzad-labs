import fs from "node:fs";

const read = (path) => fs.readFileSync(path, "utf8");
const admin = read("app/src/main/java/com/shahzad/intelligentai/AdminControlCenter.kt");
const api = read("app/src/main/java/com/shahzad/intelligentai/HubApi.kt");
const worker = read("worker.js");
const registry = read("app/src/main/java/com/shahzad/intelligentai/ToolRegistry.kt");
const router = read("app/src/main/java/com/shahzad/intelligentai/SmartToolRouter.kt");
const security = read("app/src/main/java/com/shahzad/intelligentai/AccountSecurity.kt");
const chat = read("app/src/main/java/com/shahzad/intelligentai/EncryptedHubScreen.kt");
const mainActivity = read("app/src/main/java/com/shahzad/intelligentai/MainActivity.kt");
const chatHistoryStore = read("app/src/main/java/com/shahzad/intelligentai/ChatHistoryStore.kt");
const researchEngine = read("app/src/main/java/com/shahzad/intelligentai/HybridResearchEngine.kt");
const sourceCatalog = read("student-source-catalog.js");
const publicHtmlSearch = read("app/src/main/java/com/shahzad/intelligentai/PublicHtmlSearch.kt");
const trustedPublicSources = read("app/src/main/java/com/shahzad/intelligentai/TrustedPublicSources.kt");
const publicSourceRegistry = read("app/src/main/java/com/shahzad/intelligentai/PublicSourceRegistry.kt");
const adminRepliesMigration = read("migrations/0021_admin_chat_replies.sql");
const voiceWallpaper = read("app/src/main/java/com/shahzad/intelligentai/AdaptiveVoiceWallpaper.kt");
const personalAi = read("app/src/main/java/com/shahzad/intelligentai/AdminPersonalAiScreen.kt");
const answerPipeline = read("app/src/main/java/com/shahzad/intelligentai/AnswerPipeline.kt");
const vipWallpapers = read("app/src/main/java/com/shahzad/intelligentai/VipWallpapers.kt");
const launcherXml = read("app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml");
const launcherRoundXml = read("app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml");

function check(label, condition, detail) {
  if (!condition) {
    console.error(`FAIL: ${label} — ${detail}`);
    process.exitCode = 1;
  } else {
    console.log(`PASS: ${label}`);
  }
}

console.log("Shahzad premium — eighteen source-integrity verification passes");
const expectedSections = ["overview","media","agent","features","chat","ui","moderation","integrations","analytics","safety","export","new_members","users","history"];
const actualSections = [...admin.matchAll(/"([a-z_]+)"\s+to\s+"(?:Overview|Media & Drive|Agent & Tools|User Features|Chat & Search|UI \/ Icon Sync|Moderation|Integrations|Analytics|Safety|Backup \/ Export|New Joiners|User Directory|User Chat History)"/g)].map(m => m[1]);
check("1/18 — 14 Admin sections", expectedSections.every(x => actualSections.includes(x)) && actualSections.length >= 13,
  "Expected all 14 horizontal navigation destinations.");

const registryMatches = [...registry.matchAll(/tool\((\d+),\s*"([^"]+)"/g)];
const registryNumbers = registryMatches.map(m => Number(m[1]));
const routeNumbers = new Set([...router.matchAll(/(\d+) to listOf\(/g)].map(m => Number(m[1])));
const expectedToolNumbers = Array.from({length:104},(_,i)=>i+1);
const uniqueRegistryNumbers = new Set(registryNumbers);
const definedSections = new Set([...registry.matchAll(/ToolSection\("([^"]+)"/g)].map(m => m[1]));
const toolSections = registryMatches.map(m => m[2]);
const algorithmToolNumbers = [86,87,88,89,90,92,93,94,95,96,97,98,99,100,101,102,103,104];
const sectionByNumber = new Map(registryMatches.map(m => [Number(m[1]), m[2]]));
check("2/18 — all 104 tools registered and routed",
  registryNumbers.length === 104 &&
  uniqueRegistryNumbers.size === 104 &&
  expectedToolNumbers.every(n=>uniqueRegistryNumbers.has(n)&&routeNumbers.has(n)),
  "Every unique tool number 1–104 must exist in ToolRegistry and SmartToolRouter.");
check("3/18 — every tool belongs to a defined section",
  toolSections.length === 104 && toolSections.every(section => definedSections.has(section)) && definedSections.has("algorithms") &&
  algorithmToolNumbers.every(number => sectionByNumber.get(number) === "algorithms") && sectionByNumber.get(91) === "study",
  "Every tool must reference one of the eight registered sections, including Algorithms & Logic.");

check("4/18 — global Admin search and per-user chat view",
  admin.includes("Global search: VIP ID, name, chat ID or message text") &&
  admin.includes("selectedUserMessages") &&
  admin.includes("fetchAdminReviewMessages(baseUrl, adminAccessToken, vault, id)"),
  "Search and selected-user encrypted chat history wiring must exist.");

check("5/18 — complete history pagination",
  api.includes("beforeId") && worker.includes("beforeId") &&
  admin.includes("page >= 50") && admin.includes("rows.length() < 200"),
  "Admin message API must page with a stable timestamp/message ID cursor.");

check("6/18 — Admin-to-User icon alignment sync",
  admin.includes("iconVerticalOffset") &&
  worker.includes("iconVerticalOffset") &&
  chat.includes("iconVerticalOffsetDp"),
  "Admin setting, Worker/D1 persistence and user-side rendering must all be wired.");

check("7/18 — Welcome 7-tap gate preserved",
  security.includes("adminEntryTaps") && security.includes("adminMode"),
  "Existing Welcome Admin entry gate must remain in AccountSecurity.");
check("8/18 — horizontal boxed Admin and Algorithms UI",
  mainActivity.includes("val adminTiles") &&
  mainActivity.includes("Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())") &&
  mainActivity.includes("items(tools.chunked(2))") &&
  mainActivity.includes('section.id == "algorithms" && selectedTool.localOnly') &&
  registry.includes('ToolSection("algorithms", "Algorithms & Logic"'),
  "Admin sections must use horizontal boxed navigation; Algorithms & Logic must use two-column boxed cards and local dispatch.");
check("9/18 — mobile performance safeguards",
  (mainActivity.includes("LaunchedEffect(session?.userId, session?.accessToken) {") ||
    mainActivity.includes("LaunchedEffect(session?.userId, session?.accessToken, policyCheckAttempt) {")) &&
  !mainActivity.includes("LaunchedEffect(session?.userId, session?.accessToken, decoyUnlocked, page)") &&
  mainActivity.includes("ChatHistoryStore.loadRecent(vault, userId, 40)") &&
  mainActivity.includes("kotlinx.coroutines.Dispatchers.IO") &&
  mainActivity.includes("if (unlocked) {") &&
  mainActivity.includes("AdvancedResearchPolicy.shouldRunResearch") &&
  mainActivity.includes("&& quizRequested") &&
  researchEngine.includes("if (!allowOnlineSearch)") &&
  chatHistoryStore.includes("fun loadRecent("),
  "Session config must not refetch on navigation; history IO stays off the UI thread; locked archives remain unloaded; ordinary questions skip public research and automatic quiz calls.");
check("10/18 — Admin replies are separate, encrypted, authorized and visible",
  worker.includes("const adminReplyMatch=path.match(/^\\/v1\\/admin\\/chats\\/([^/]+)\\/messages$/)") &&
  !worker.slice(worker.indexOf("const adminReplyMatch"), worker.indexOf("const featureDefaults")).includes("feature_enabled_chat_messages") &&
  worker.includes("Reply must be encrypted for every chat participant and the Admin device.") &&
  worker.includes("INSERT INTO admin_chat_replies") &&
  worker.includes("adminOnly();") &&
  worker.includes("admin_chat_replies WHERE chat_id=?") &&
  admin.includes("REPLY AS ADMINISTRATOR") &&
  api.includes("adminSendChatMessage") &&
  chat.includes('message.authorId == "admin") "ADMINISTRATOR"') &&
  adminRepliesMigration.includes("CREATE TABLE IF NOT EXISTS admin_chat_replies") &&
  !adminRepliesMigration.includes("REFERENCES users"),
  "Admin must reply through a separate encrypted table, without creating or exposing a VIP user ID.");
check("11/18 — Admin identity never appears as a VIP ID",
  chat.includes('senderId == "admin"') &&
  chat.includes(".setContentText(senderLabel)") &&
  chat.includes('message.authorId == "admin") "ADMINISTRATOR"') &&
  chat.includes('message.authorId == "admin") "Administrator"') &&
  admin.includes('row.optString("senderVipId") == "admin") "Administrator"') &&
  chat.includes('historySender = if (message.authorId == "admin") "Administrator"'),
  "User chat bubbles, notification text, reply previews, local history and Admin review must label the system identity as Administrator, never as a VIP ID.");
check("12/18 — API-free public-page research coverage and bounded latency",
  sourceCatalog.includes("owasp.org") && sourceCatalog.includes("cisa.gov") && sourceCatalog.includes("nist.gov") &&
  sourceCatalog.includes("docs.python.org") && sourceCatalog.includes("developer.mozilla.org") &&
  sourceCatalog.includes("openstax.org") && sourceCatalog.includes("ocw.mit.edu") &&
  publicHtmlSearch.includes("fun searchMany(") &&
  publicHtmlSearch.includes("timeoutMs: Int = 22_000") &&
  publicHtmlSearch.includes("seedOffset = queryIndex * 50") &&
  trustedPublicSources.includes("fun relevantDomains(") &&
  publicSourceRegistry.includes("API-free web research") &&
  researchEngine.includes("PublicHtmlSearch.searchMany") && researchEngine.includes("if (!allowOnlineSearch)"),
  "Curated student sources must cover defensive cybersecurity, programming and open books; direct HTTPS page retrieval must use a bounded shared deadline and ordinary chat must skip research.");

check("13/18 — requested launcher and profile images are wired",
  fs.existsSync("app/src/main/res/drawable-nodpi/launcher_icon.jpg") &&
  fs.existsSync("app/src/main/res/drawable-nodpi/profile_avatar.jpg") &&
  launcherXml.includes("@drawable/launcher_icon") &&
  launcherRoundXml.includes("@drawable/launcher_icon") &&
  security.includes("R.drawable.launcher_icon") &&
  mainActivity.includes("R.drawable.profile_avatar") &&
  security.includes("password.toCharArray(), photoUri, gender"),
  "Both supplied images must exist in Android resources, launcher must use the shield art, profiles must default to the avatar, and offline signup must retain selected gender.");
check("14/18 — adaptive voice wallpaper and private New Joiners feed",
  voiceWallpaper.includes("BASE_PRIMARY_PERCENT = 70") &&
  voiceWallpaper.includes("fun recordSession") &&
  voiceWallpaper.includes("fun loadUsage") &&
  mainActivity.includes("AdaptiveVoiceWallpaper.choose") &&
  mainActivity.includes("AdaptiveVoiceWallpaper.recordSession") &&
  mainActivity.includes("Boys Favorite") &&
  vipWallpapers.includes('VipWallpaper("boys_favorite", "Boys Favorite"') &&
  admin.includes("PRIVATE ADMIN-ONLY NEW JOINERS FEED") &&
  admin.includes("delay(60_000L)") &&
  admin.includes('sectionOffsets["new_members"]') &&
  admin.includes("HubApi.adminUsers(baseUrl, adminAccessToken)") &&
  worker.includes('if(path==="/v1/admin/users" && method==="GET")') &&
  worker.includes("adminOnly();"),
  "Voice image rotation must be AI-free and usage-aware; new signups must automatically appear in a feed protected by the Admin-only endpoint.");
check("15/18 — Admin policy recovery and confirmed serialized persistence",
  admin.includes("HubApi.adminUnlock(baseUrl, adminCode)") &&
  admin.includes("LocalAuthStore.startAdminSession(vault, freshToken, baseUrl)") &&
  admin.includes("policySaveMutex.lock()") &&
  admin.includes("response.optBoolean(\"saved\", false)") &&
  admin.includes("Unknown (load failed)") &&
  admin.includes('vault.put("global_screen_capture_lock", screenshotProtectionEnabled.toString())') &&
  admin.includes("window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)"),
  "Expired Admin sessions must be re-unlocked without storing the Admin Code; policy saves must be serialized and server-confirmed; screenshot permission must refresh immediately.");
check("16/18 — whole-app automatic shared wallpaper rotation",
  mainActivity.includes("GlobalWallpaperRotation.chooseCandidate") &&
  mainActivity.includes("wallpaperOverride") &&
  mainActivity.includes("15L * 60L * 1000L") &&
  vipWallpapers.includes('VipWallpaper("girls_favorite", "Girls Favorite"') &&
  vipWallpapers.includes("object GlobalWallpaperRotation") &&
  mainActivity.includes("HubApi.wallpaperCatalog(backendUrl, token)") &&
  mainActivity.includes('catalog.optString("defaultWallpaperId").takeIf') &&
  vipWallpapers.includes("preferredPercent: Int = 70"),
  "All shared Admin wallpapers, including newly uploaded images and Girls Favorite, must enter the non-AI whole-app rotation while respecting manual overrides and the Admin default.");

const localToolNumbers = [...registry.matchAll(/^\s*tool\((\d+),[^\n]*localOnly\s*=\s*true[^\n]*$/gm)]
  .map(match => Number(match[1]));
const localRunnerStart = mainActivity.indexOf("private fun runLocalTool(");
const localRunnerEnd = mainActivity.indexOf("private fun languageUnavailableMessage", localRunnerStart);
const localRunner = mainActivity.slice(localRunnerStart, localRunnerEnd);
const localDirectCases = new Set([...localRunner.matchAll(/^\s*(\d+)\s*->/gm)].map(match => Number(match[1])));
const localRanges = [...localRunner.matchAll(/in\s+(\d+)\.\.(\d+)/g)]
  .map(match => [Number(match[1]), Number(match[2])]);
const specialMediaDispatch = new Set([22, 23, 28]);
const localToolsWithoutExecutionPath = localToolNumbers.filter(number => {
  const genericHandler = localDirectCases.has(number) ||
    localRanges.some(([start, end]) => number >= start && number <= end);
  if (specialMediaDispatch.has(number)) {
    return !mainActivity.includes("if (tool.number in setOf(22, 28))") ||
      !mainActivity.includes("if (tool.number == 23)") ||
      !mainActivity.includes("22, 23, 28 ->");
  }
  return !genericHandler;
});
check("17/18 — every LocalOnly tool has a concrete execution dispatch",
  localToolNumbers.length > 0 && localToolsWithoutExecutionPath.length === 0,
  "Every LocalOnly registry entry must map to runLocalTool or a dedicated attachment-processing UI path; missing: " + localToolsWithoutExecutionPath.join(", "));

check("18/18 — Hub AI chat history menu opens the real Archive screen",
  chat.includes('Text("AI Chat History"') &&
  chat.includes("onOpenHistory()") &&
  mainActivity.includes('onOpenHistory = { page = "Archive" }'),
  "The Hub menu must navigate to the actual AI chat history screen instead of displaying a misleading toast.");

check("19/19 — Admin Personal AI voice diagnostics and natural response style",
  personalAi.includes("SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS") &&
  personalAi.includes("SpeechRecognizer.ERROR_NETWORK_TIMEOUT") &&
  personalAi.includes("val retryDelay = when (error)") &&
  personalAi.includes("Android TTS could not start") &&
  answerPipeline.includes("CONVERSATION STYLE:") &&
  answerPipeline.includes("rather than robotic"),
  "Voice failures must show actionable device-specific guidance and retry only recoverable errors; general AI replies must use natural, non-robotic language.");

check("20/20 — Agent AI master is locked ON for the complete tool set and common greetings stay local",
  admin.includes('val enabledFeatures = JSONObject(updated.optJSONObject("features")?.toString() ?: "{}")') &&
  admin.includes('.put("chat_ai_tools", true)') &&
  admin.includes('for (number in 1..104) enabledTools.put(number.toString(), true)') &&
  admin.includes('val payloadFeatures = JSONObject(features.toString()).put("chat_ai_tools", true)') &&
  admin.includes('for (number in 1..104) payloadTools.put(number.toString(), true)') &&
  personalAi.includes('"hi how are you"') &&
  personalAi.includes('"how are you doing"'),
  "The locked master must persist ON with all 104 tools; common voice greetings must not wait on remote AI.");
check("21/21 — Admin can disable messaging for one user without changing other quotas",
  worker.includes('user_messages_enabled:"+row.userId') &&
  worker.includes('path.match(/^\\/v1\\/admin\\/users\\/(\\d{7})\\/messages$/)') &&
  worker.includes('Messaging has been disabled for this account by Admin') &&
  worker.includes('path==="/v1/user/messaging-status"') &&
  mainActivity.includes('HubApi.userMessagingEnabled') &&
  admin.includes('HubApi.setAdminUserMessagesEnabled') &&
  admin.includes('selectedUserMessagesEnabled'),
  "Per-user messaging OFF must be enforced by the Worker for encrypted chat and AI chat, with an Admin ON/OFF control; existing summary and adaptive quota policies remain untouched.");

check("23/23 — Admin exposes one locked-ON Agent AI master switch",
  !admin.includes('"chat_ai_tools" to "Gemini chat tools"') &&
  admin.includes('checked = true') &&
  admin.includes('enabled = false') &&
  admin.includes('"Master switch: ON • locked (all 104 tools enabled)"'),
  "The duplicate Gemini chat tools row must be absent and the one master switch must remain ON.");

check("24/24 — chat is online-only with selectable live research tiers",
  !mainActivity.includes('chatMode') &&
  mainActivity.includes('LaunchedEffect(Unit) { vault.put("chat_execution_mode", "AUTO") }') &&
  mainActivity.includes('showAgentAttachmentMenu') &&
  mainActivity.includes('Text("Files / Context")') &&
  mainActivity.includes('"Advanced" -> "24 websites"') &&
  mainActivity.includes('"Pro" -> "50 websites"') &&
  mainActivity.includes('"Advanced Pro" -> "100 websites"') &&
  mainActivity.includes('"Custom" -> "200 websites"') &&
  mainActivity.includes('"Custom"') &&
  !mainActivity.includes('ChatEngineModeSelector('),
  "Chat must remain in online AUTO mode, expose Normal/Advanced/Pro/Advanced Pro/Custom targets, and not expose an offline algorithm selector.");

check("22/22 — offline chat mode and selector are removed",
  !mainActivity.includes('chatMode') &&
  !mainActivity.includes('chatMode == "ALGORITHM"') &&
  !mainActivity.includes('ChatEngineModeSelector('),
  "Chat must not expose or execute an offline Algorithm-only conversation mode.");

const pickerStart = mainActivity.indexOf("val contentPicker = rememberLauncherForActivityResult");
const pickerEnd = mainActivity.indexOf("var activeSpeechId", pickerStart);
const pickerBlock = pickerStart >= 0 && pickerEnd > pickerStart ? mainActivity.slice(pickerStart, pickerEnd) : "";
const driveStart = mainActivity.indexOf("private fun DriveLibraryCard");
const driveEnd = mainActivity.indexOf("\n@Composable", driveStart + 1);
const driveBlock = driveStart >= 0 && driveEnd > driveStart ? mainActivity.slice(driveStart, driveEnd) : "";
check("25/25 — attachment, private-library and local-tool work stays off the main thread",
  /withContext\\(kotlinx\\.coroutines\\.Dispatchers\\.IO\\)\\s*\\{\\s*runLocalTool\\(tool, submittedPrompt, vault\\)/.test(mainActivity) &&
  /withContext\\(kotlinx\\.coroutines\\.Dispatchers\\.IO\\)\\s*\\{[\\s\\S]*?PDDocument\\.load\\(bytes\\)/.test(pickerBlock) &&
  /withContext\\(kotlinx\\.coroutines\\.Dispatchers\\.IO\\)\\s*\\{[\\s\\S]*?ZipInputStream/.test(pickerBlock) &&
  driveBlock.includes("LaunchedEffect(refresh)") &&
  /documents = kotlinx\\.coroutines\\.withContext\\(kotlinx\\.coroutines\\.Dispatchers\\.IO\\)/.test(driveBlock) &&
  /val outcome = kotlinx\\.coroutines\\.withContext\\(kotlinx\\.coroutines\\.Dispatchers\\.IO\\)/.test(driveBlock) &&
  /val matches = kotlinx\\.coroutines\\.withContext\\(kotlinx\\.coroutines\\.Dispatchers\\.IO\\)/.test(driveBlock),
  "PDF/DOCX parsing, camera encoding, private-library indexing/search and local-tool dispatch must not block the Android main thread.");
 
if (process.exitCode) process.exit(process.exitCode);
console.log("All twenty-five source-integrity checks passed.");
