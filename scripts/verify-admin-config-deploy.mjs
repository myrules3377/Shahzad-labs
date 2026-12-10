import assert from "node:assert/strict";
import { createHmac } from "node:crypto";
import { readFile } from "node:fs/promises";
import worker from "../worker.js";

const secret = "preview-admin-config-test-secret-32-bytes";
const now = Math.floor(Date.now() / 1000);
const b64u = value => Buffer.from(value).toString("base64url");
function makeToken(role, sub, expiresAt = now + 3600) {
  const header = b64u(JSON.stringify({ alg: "HS256", typ: "JWT" }));
  const payload = b64u(JSON.stringify({ sub, role, name: "Synthetic test", iss: "shahzad-premium", iat: now, exp: expiresAt }));
  const input = header + "." + payload;
  return input + "." + createHmac("sha256", secret).update(input).digest("base64url");
}

class MockStatement {
  constructor(db, sql) { this.db = db; this.sql = sql; this.values = []; }
  bind(...values) { this.values = values; return this; }
  async first() {
    if (this.sql.includes("SELECT value FROM app_settings WHERE key=?")) {
      const value = this.db.settings.get(String(this.values[0]));
      return value === undefined ? null : { value };
    }
    if (this.sql.includes("SELECT 1 AS yes FROM users WHERE user_id=?")) return { yes: 1 };
    if (this.sql.startsWith("INSERT INTO api_rate_limits")) return { request_count: 1 };
    return null;
  }
  async all() { return { results: [] }; }
  async run() {
    if (this.sql.startsWith("INSERT INTO app_settings")) {
      this.db.settings.set(String(this.values[0]), String(this.values[1]));
    }
    return { success: true, meta: { changes: 1 } };
  }
}
class MockD1 {
  constructor() { this.settings = new Map(); }
  prepare(sql) { return new MockStatement(this, sql); }
  async batch(statements) {
    const results = [];
    for (const statement of statements) results.push(await statement.run());
    return results;
  }
}

const db = new MockD1();
const env = { dp: db, JWT_SECRET: secret, AI: { run: async () => ({ response: "Cloudflare fallback OK" }) } };
const adminToken = makeToken("ADMIN", "admin");
const userToken = makeToken("USER", "1234567");
// The integration fixture represents a user who accepted the current policy.
db.settings.set("policy_published", JSON.stringify({ version: 1, pages: [{ id: "terms", title: "Terms", content: "Test policy" }] }));
db.settings.set("policy_acceptance:1234567", JSON.stringify({ version: 1, acceptedAt: new Date().toISOString() }));
async function request(path, method = "GET", body, token = adminToken) {
  const response = await worker.fetch(new Request("https://preview.example.test" + path, {
    method,
    headers: { Authorization: "Bearer " + token, "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body)
  }), env, {});
  return { status: response.status, data: await response.json() };
}

const legacyProviderStatus = await request("/v1/admin/ai/providers");
assert.equal(legacyProviderStatus.status, 200, "legacy Admin provider status must load without a temporal-dead-zone error");
assert.equal(legacyProviderStatus.data.providers.gemini.configured, false);
const initial = await request("/v1/admin/config");
assert.equal(initial.status, 200);
assert.equal(initial.data.toolsMasterEnabled, true, "Agent Tools master switch must remain ON in the draft");
assert.equal(initial.data.features.web_research, true, "General Web Research must default ON");
assert.equal(initial.data.hasUndeployedChanges, true, "locked-ON Agent Tools draft must be pending until first deployment");
const aiBlockedByDefault = await request("/v1/ai/chat", "POST", { prompt: "hello" }, userToken);
assert.equal(aiBlockedByDefault.status, 403, "missing AI feature setting must respect its secure OFF default");

// Admin can disable one account's messaging independently of every AI quota policy.
const messagingOff = await request("/v1/admin/users/1234567/messages", "PATCH", { enabled: false }, adminToken);
assert.equal(messagingOff.status, 200, "Admin must be able to disable messaging for one user");
assert.equal(messagingOff.data.messagesEnabled, false);
const messagingStatus = await request("/v1/user/messaging-status", "GET", undefined, userToken);
assert.equal(messagingStatus.status, 200);
assert.equal(messagingStatus.data.enabled, false, "user messaging status must reflect the Admin switch");
const aiChatBlockedByAdmin = await request("/v1/ai/chat", "POST", { prompt: "hello" }, userToken);
assert.equal(aiChatBlockedByAdmin.status, 403, "Admin messaging OFF must block AI chat before provider authorization");
assert.match(aiChatBlockedByAdmin.data.error, /messaging has been disabled/i);
const messagingOn = await request("/v1/admin/users/1234567/messages", "PATCH", { enabled: true }, adminToken);
assert.equal(messagingOn.status, 200, "Admin must be able to restore messaging");
assert.equal((await request("/v1/user/messaging-status", "GET", undefined, userToken)).data.enabled, true);

// A stale acceptance must be blocked at the API boundary, while policy recovery routes stay reachable.
db.settings.set("policy_acceptance:1234567", JSON.stringify({ version: 0 }));
const stalePolicy = await request("/v1/tools/authorize", "POST", { toolNumber: 5 }, userToken);
assert.equal(stalePolicy.status, 428, "protected APIs must require the latest published policy version");
const policyStatus = await request("/v1/policy/status", "GET", undefined, userToken);
assert.equal(policyStatus.status, 200, "users must still be able to inspect the policy status while gated");
db.settings.set("policy_acceptance:1234567", JSON.stringify({ version: 1, acceptedAt: new Date().toISOString() }));

const blocked = await request("/v1/tools/authorize", "POST", { toolNumber: 5 }, userToken);
assert.equal(blocked.status, 403, "tools remain blocked until the locked-ON draft is deployed");
assert.match(blocked.data.error, /Master is OFF/i);

const saved = await request("/v1/admin/config", "PATCH", {
  toolsMasterEnabled: true,
  features: { web_research: false, ziauddin_academic_research: true, chat_ai_tools: true },
  tools: { "5": true }
});
assert.equal(saved.status, 200);
assert.equal(saved.data.saved, true);
assert.equal(saved.data.hasUndeployedChanges, true, "Save must create a pending draft");

const beforeDeploy = await request("/v1/admin/config");
assert.equal(beforeDeploy.data.features.web_research, false, "Admin must see its saved draft");
assert.equal(beforeDeploy.data.active.features.web_research, true, "draft must not activate before Deploy");
assert.equal(beforeDeploy.data.active.toolsMasterEnabled, false, "tool master must remain OFF before Deploy");
const stillBlocked = await request("/v1/tools/authorize", "POST", { toolNumber: 5 }, userToken);
assert.equal(stillBlocked.status, 403, "users must not receive draft changes before Deploy");

const deployed = await request("/v1/admin/config/deploy", "POST", {});
assert.equal(deployed.status, 200);
assert.equal(deployed.data.deployed, true);

const afterDeploy = await request("/v1/admin/config");
assert.equal(afterDeploy.data.hasUndeployedChanges, false, "Deploy must clear pending deployment state");
assert.equal(afterDeploy.data.active.features.web_research, false, "Deploy must apply the Admin web research setting");
assert.equal(afterDeploy.data.active.toolsMasterEnabled, true, "Deploy must activate the Agent Tools master switch");
assert.equal(afterDeploy.data.active.features.chat_ai_tools, true, "Deploy must activate the AI chat feature.");
const allowed = await request("/v1/tools/authorize", "POST", { toolNumber: 5 }, userToken);
assert.equal(allowed.status, 200, "user tool authorization must succeed after Deploy");
assert.equal(allowed.data.allowed, true);

// Recover an older deployment where the single master switch is ON but one
// individual tool was left OFF by a previous partial configuration.
db.settings.set("tool_enabled_6", "false");
db.settings.set("feature_enabled_chat_ai_tools", "false");
const legacyConfig = await request("/v1/admin/config");
assert.equal(legacyConfig.data.toolsMasterEnabled, true);
assert.equal(legacyConfig.data.features.chat_ai_tools, true,
  "the single Agent AI master switch must repair the legacy AI feature flag");
assert.equal(legacyConfig.data.tools["6"], true,
  "the single Agent AI master switch must repair legacy per-tool flags in the deploy draft");
assert.equal(legacyConfig.data.hasUndeployedChanges, true,
  "legacy partial Agent AI configuration must be surfaced as pending deployment");
const repairedDeploy = await request("/v1/admin/config/deploy", "POST", {});
assert.equal(repairedDeploy.status, 200);
assert.equal(repairedDeploy.data.deployed, true);
assert.equal(db.settings.get("tool_enabled_6"), "true",
  "Deploy must enable every registered tool when the master switch is ON");
assert.equal(db.settings.get("feature_enabled_chat_ai_tools"), "true");
const repairedTool = await request("/v1/tools/authorize", "POST", { toolNumber: 6 }, userToken);
assert.equal(repairedTool.status, 200,
  "a tool blocked by stale legacy flags must become available after Admin deploy");

// A corrupted first-provider secret must not abort the provider chain.
db.settings.set("ai_key_gemini_enc", "broken-ciphertext");
const recovered = await request("/v1/ai/tool", "POST", { prompt: "Reply OK", toolNumber: 5 }, userToken);
assert.equal(recovered.status, 200, "AI must continue to the next configured provider when one encrypted key cannot be decrypted");
assert.equal(recovered.data.provider, "cloudflare");
assert.equal(recovered.data.text, "Cloudflare fallback OK");

// Missing individual settings must fail closed both on the permission endpoint
// and on direct AI execution routes, even while the master switch is ON.
db.settings.delete("tool_enabled_6");
const missingIndividual = await request("/v1/tools/authorize", "POST", { toolNumber: 6 }, userToken);
assert.equal(missingIndividual.status, 403, "missing individual tool setting must not inherit an accidental allow");
assert.match(missingIndividual.data.error, /disabled by Admin/i);
const directBypass = await request("/v1/ai/tool", "POST", { prompt: "test", toolNumber: 6 }, userToken);
assert.equal(directBypass.status, 403, "direct AI execution must enforce the same per-tool Admin permission.");
assert.match(directBypass.data.error, /disabled by Admin/i);

// Exercise the real Worker policy draft/save/publish routes with an authenticated Admin fixture.
const expiredAdminToken = makeToken("ADMIN", "admin", now - 1);
const expiredPolicyRead = await request("/v1/admin/policy", "GET", undefined, expiredAdminToken);
assert.equal(expiredPolicyRead.status, 401, "expired Admin sessions must be rejected clearly by the Worker");
const policyPages = Array.from({ length: 16 }, (_, index) => ({
  id: "policy-test-" + (index + 1),
  title: "Policy test page " + (index + 1),
  content: "Verified policy fixture content " + (index + 1)
}));
const policyDraftSave = await request("/v1/admin/policy", "PATCH", { pages: policyPages });
assert.equal(policyDraftSave.status, 200, "Admin must be able to save a complete policy draft");
assert.equal(policyDraftSave.data.saved, true);
assert.equal(policyDraftSave.data.draft.pages.length, 16);
const policyDraftRead = await request("/v1/admin/policy");
assert.equal(policyDraftRead.status, 200);
assert.equal(policyDraftRead.data.draft.pages.length, 16, "saved policy draft must survive a separate read");
const policyPublish = await request("/v1/admin/policy/publish", "POST", {});
assert.equal(policyPublish.status, 200, "Admin must be able to publish the saved policy draft");
assert.equal(policyPublish.data.published, true);
assert.equal(policyPublish.data.policy.version, 2, "publishing must increment the policy version");
assert.equal(policyPublish.data.policy.pages.length, 16);
const publishedPolicyRead = await request("/v1/policy", "GET", undefined, userToken);
assert.equal(publishedPolicyRead.status, 200);
assert.equal(publishedPolicyRead.data.version, 2, "users must receive the newly published policy version");

const adminUi = await readFile(new URL("../app/src/main/java/com/shahzad/intelligentai/AdminControlCenter.kt", import.meta.url), "utf8");
assert.match(adminUi, /saveConfigDraft\(\)/, "Admin UI must expose an explicit Save action");
assert.match(adminUi, /deployConfig\(\)/, "Admin UI must expose a separate Deploy action");
assert.match(adminUi, /Color\(0xFFD32F2F\)/, "pending Deploy button must be red");
assert.match(adminUi, /Color\.White/, "completed Deploy button must become white");
assert.match(adminUi, /horizontalScroll\(rememberScrollState\(\)\)/, "provider controls must be arranged in a horizontal row");
assert.match(adminUi, /\.put\("enabled", draftEnabled\)/, "provider save must preserve SQLite integer enabled state");
const vaultSource = await readFile(new URL("../app/src/main/java/com/shahzad/intelligentai/SecureVault.kt", import.meta.url), "utf8");
assert.match(vaultSource, /shahzad-labs-phase2-preview\.myrules3377\.workers\.dev/);
assert.match(vaultSource, /fun SecureVault\.backendBaseUrl\(\): String = PREVIEW_BACKEND_URL/);
const authSource = await readFile(new URL("../app/src/main/java/com/shahzad/intelligentai/AccountSecurity.kt", import.meta.url), "utf8");
assert.match(authSource, /val serverUrl = remember \{ vault\.backendBaseUrl\(\) \}/, "Admin and user authentication must use the same fixed Preview Worker as authenticated API calls.");
assert.doesNotMatch(authSource, /vault\.get\("hub_backend_url"\).*restless-star-1b06/, "Authentication must not issue Preview-bound app sessions from the Production Worker.");
const workerSource = await readFile(new URL("../worker.js", import.meta.url), "utf8");
assert.match(workerSource, /GOOGLE_REDIRECT_URI \|\| "https:\/\/shahzad-labs-phase2-preview\.myrules3377\.workers\.dev\/v1\/drive\/oauth\/callback"/,
  "Preview Google Drive OAuth must default to the isolated Preview Worker.");
assert.match(workerSource, /redirectUrl\.origin!==\"https:\/\/shahzad-labs-phase2-preview\.myrules3377\.workers\.dev\"/,
  "Preview Google Drive OAuth must reject a Production callback host.");
const backendCard = await readFile(new URL("../app/src/main/java/com/shahzad/intelligentai/RestrictedFeatureNotice.kt", import.meta.url), "utf8");
assert.match(backendCard, /onEndpointSaved\(PREVIEW_BACKEND_URL\)/);
assert.match(backendCard, /shahzad-labs-phase2-preview\.myrules3377\.workers\.dev/);
assert.match(backendCard, /uri\.host\?\.equals\("shahzad-labs-phase2-preview/);
assert.doesNotMatch(backendCard, /vault\.put\("hub_backend_url", endpoint\)/, "Admin tokens must never be sent to an arbitrary saved endpoint.");

console.log("Admin config draft/save/deploy lifecycle, user activation, horizontal provider rows and Preview URL safety checks passed.");
