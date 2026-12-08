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
const publicResearch = read("public-research.js");
const adminRepliesMigration = read("migrations/0021_admin_chat_replies.sql");

function check(label, condition, detail) {
  if (!condition) {
    console.error(`FAIL: ${label} — ${detail}`);
    process.exitCode = 1;
  } else {
    console.log(`PASS: ${label}`);
  }
}

console.log("Shahzad premium — twelve source-integrity verification passes");
const expectedSections = ["overview","media","agent","features","chat","ui","moderation","integrations","analytics","safety","export","users","history"];
const actualSections = [...admin.matchAll(/"([a-z]+)" to "(?:Overview|Media & Drive|Agent & Tools|User Features|Chat & Search|UI \/ Icon Sync|Moderation|Integrations|Analytics|Safety|Backup \/ Export|User Directory|User Chat History)"/g)].map(m => m[1]);
check("1/11 — 13 Admin sections", expectedSections.every(x => actualSections.includes(x)) && actualSections.length >= 13,
  "Expected all 13 horizontal navigation destinations.");

const registryMatches = [...registry.matchAll(/tool\((\d+),\s*"([^"]+)"/g)];
const registryNumbers = registryMatches.map(m => Number(m[1]));
const routeNumbers = new Set([...router.matchAll(/(\d+) to listOf\(/g)].map(m => Number(m[1])));
const expectedToolNumbers = Array.from({length:104},(_,i)=>i+1);
const uniqueRegistryNumbers = new Set(registryNumbers);
const definedSections = new Set([...registry.matchAll(/ToolSection\("([^"]+)"/g)].map(m => m[1]));
const toolSections = registryMatches.map(m => m[2]);
const algorithmToolNumbers = [86,87,88,89,90,92,93,94,95,96,97,98,99,100,101,102,103,104];
const sectionByNumber = new Map(registryMatches.map(m => [Number(m[1]), m[2]]));
check("2/11 — all 104 tools registered and routed",
  registryNumbers.length === 104 &&
  uniqueRegistryNumbers.size === 104 &&
  expectedToolNumbers.every(n=>uniqueRegistryNumbers.has(n)&&routeNumbers.has(n)),
  "Every unique tool number 1–104 must exist in ToolRegistry and SmartToolRouter.");
check("3/11 — every tool belongs to a defined section",
  toolSections.length === 104 && toolSections.every(section => definedSections.has(section)) && definedSections.has("algorithms") &&
  algorithmToolNumbers.every(number => sectionByNumber.get(number) === "algorithms") && sectionByNumber.get(91) === "study",
  "Every tool must reference one of the eight registered sections, including Algorithms & Logic.");

check("4/11 — global Admin search and per-user chat view",
  admin.includes("Global search: VIP ID, name, chat ID or message text") &&
  admin.includes("selectedUserMessages") &&
  admin.includes("fetchAdminReviewMessages(baseUrl, token, vault, id)"),
  "Search and selected-user encrypted chat history wiring must exist.");

check("5/11 — complete history pagination",
  api.includes("beforeId") && worker.includes("beforeId") &&
  admin.includes("page >= 50") && admin.includes("rows.length() < 200"),
  "Admin message API must page with a stable timestamp/message ID cursor.");

check("6/11 — Admin-to-User icon alignment sync",
  admin.includes("iconVerticalOffset") &&
  worker.includes("iconVerticalOffset") &&
  chat.includes("iconVerticalOffsetDp"),
  "Admin setting, Worker/D1 persistence and user-side rendering must all be wired.");

check("7/11 — Welcome 7-tap gate preserved",
  security.includes("adminEntryTaps") && security.includes("adminMode"),
  "Existing Welcome Admin entry gate must remain in AccountSecurity.");
check("8/11 — horizontal boxed Admin and Algorithms UI",
  mainActivity.includes("val adminTiles") &&
  mainActivity.includes("Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())") &&
  mainActivity.includes("items(tools.chunked(2))") &&
  mainActivity.includes('section.id == "algorithms" && selectedTool.localOnly') &&
  registry.includes('ToolSection("algorithms", "Algorithms & Logic"'),
  "Admin sections must use horizontal boxed navigation; Algorithms & Logic must use two-column boxed cards and local dispatch.");
check("9/11 — mobile performance safeguards",
  mainActivity.includes("LaunchedEffect(session?.userId, session?.accessToken) {") &&
  !mainActivity.includes("LaunchedEffect(session?.userId, session?.accessToken, decoyUnlocked, page)") &&
  mainActivity.includes("ChatHistoryStore.loadRecent(vault, userId, 40)") &&
  mainActivity.includes("kotlinx.coroutines.Dispatchers.IO") &&
  mainActivity.includes("if (unlocked) {") &&
  mainActivity.includes("PublicResearchIntent.shouldSearchPublicly(submittedPrompt)") &&
  mainActivity.includes("&& quizRequested") &&
  researchEngine.includes("if (!allowOnlineSearch)") &&
  chatHistoryStore.includes("fun loadRecent("),
  "Session config must not refetch on navigation; history IO stays off the UI thread; locked archives remain unloaded; ordinary questions skip public research and automatic quiz calls.");
check("10/11 — Admin replies are separate, encrypted, authorized and visible",
  worker.includes("const adminReplyMatch=path.match(/^\\/v1\\/admin\\/chats\\/([^/]+)\\/messages$/)") &&
  worker.includes("feature_enabled_chat_messages") &&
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
check("11/12 — Admin identity never appears as a VIP ID",
  chat.includes('senderId == "admin"') &&
  chat.includes(".setContentText(senderLabel)") &&
  chat.includes('message.authorId == "admin") "ADMINISTRATOR"') &&
  chat.includes('message.authorId == "admin") "Administrator"') &&
  admin.includes('row.optString("senderVipId") == "admin") "Administrator"'),
  "User chat bubbles, notification text, reply previews, local history and Admin review must label the system identity as Administrator, never as a VIP ID.");
check("12/12 — student IT research coverage and bounded latency",
  sourceCatalog.includes("owasp.org") && sourceCatalog.includes("cisa.gov") && sourceCatalog.includes("nist.gov") &&
  sourceCatalog.includes("docs.python.org") && sourceCatalog.includes("developer.mozilla.org") &&
  sourceCatalog.includes("openstax.org") && sourceCatalog.includes("ocw.mit.edu") &&
  publicResearch.includes("buildStudentSearchQuery") && publicResearch.includes("isCatalogSource") &&
  publicResearch.includes("Math.min(8") && publicResearch.includes("Math.min(5000") &&
  researchEngine.includes("studentResourceIntent") && researchEngine.includes("if (!allowOnlineSearch)"),
  "Trusted student domains must cover defensive cybersecurity, programming and open books; general chat must continue to skip public search.");
if (process.exitCode) process.exit(process.exitCode);
console.log("All twelve source-integrity checks passed.");
