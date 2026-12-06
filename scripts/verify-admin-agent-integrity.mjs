import fs from "node:fs";

const read = (path) => fs.readFileSync(path, "utf8");
const admin = read("app/src/main/java/com/shahzad/intelligentai/AdminControlCenter.kt");
const api = read("app/src/main/java/com/shahzad/intelligentai/HubApi.kt");
const worker = read("worker.js");
const registry = read("app/src/main/java/com/shahzad/intelligentai/ToolRegistry.kt");
const router = read("app/src/main/java/com/shahzad/intelligentai/SmartToolRouter.kt");
const security = read("app/src/main/java/com/shahzad/intelligentai/AccountSecurity.kt");
const chat = read("app/src/main/java/com/shahzad/intelligentai/EncryptedHubScreen.kt");

function check(label, condition, detail) {
  if (!condition) {
    console.error(`FAIL: ${label} — ${detail}`);
    process.exitCode = 1;
  } else {
    console.log(`PASS: ${label}`);
  }
}

console.log("Shahzad Labs — six source-integrity verification passes");
const expectedSections = ["overview","media","agent","features","chat","ui","moderation","integrations","analytics","safety","export","users","history"];
const actualSections = [...admin.matchAll(/"([a-z]+)" to "(?:Overview|Media & Drive|Agent & Tools|User Features|Chat & Search|UI \/ Icon Sync|Moderation|Integrations|Analytics|Safety|Backup \/ Export|User Directory|User Chat History)"/g)].map(m => m[1]);
check("1/6 — 13 Admin sections", expectedSections.every(x => actualSections.includes(x)) && actualSections.length >= 13,
  "Expected all 13 horizontal navigation destinations.");

const registryNumbers = new Set([...registry.matchAll(/tool\((\d+),/g)].map(m => Number(m[1])));
const routeNumbers = new Set([...router.matchAll(/(\d+) to listOf\(/g)].map(m => Number(m[1])));
check("2/6 — tools 1–50 registered and routed",
  Array.from({length:50},(_,i)=>i+1).every(n=>registryNumbers.has(n)&&routeNumbers.has(n)),
  "Every tool number 1–50 must exist in ToolRegistry and SmartToolRouter.");

check("3/6 — global Admin search and per-user chat view",
  admin.includes("Global search: VIP ID, name, chat ID or message text") &&
  admin.includes("selectedUserMessages") &&
  admin.includes("fetchAdminReviewMessages(baseUrl, token, vault, id)"),
  "Search and selected-user encrypted chat history wiring must exist.");

check("4/6 — complete history pagination",
  api.includes("beforeId") && worker.includes("beforeId") &&
  admin.includes("page >= 50") && admin.includes("rows.length() < 200"),
  "Admin message API must page with a stable timestamp/message ID cursor.");

check("5/6 — Admin-to-User icon alignment sync",
  admin.includes("iconVerticalOffset") &&
  worker.includes("iconVerticalOffset") &&
  chat.includes("iconVerticalOffsetDp"),
  "Admin setting, Worker/D1 persistence and user-side rendering must all be wired.");

check("6/6 — Welcome 7-tap gate preserved",
  security.includes("adminEntryTaps") && security.includes("adminMode"),
  "Existing Welcome Admin entry gate must remain in AccountSecurity.");
if (process.exitCode) process.exit(process.exitCode);
console.log("All six source-integrity checks passed.");
