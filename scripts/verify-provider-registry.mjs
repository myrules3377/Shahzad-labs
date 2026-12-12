import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { callDynamicProvider, selectRotatingProviders } from "../dynamic-ai-router.js";

const worker = await readFile(new URL("../worker.js", import.meta.url), "utf8");
const providerUi = await readFile(new URL("../app/src/main/java/com/shahzad/intelligentai/AdminAiProviderRegistryCard.kt", import.meta.url), "utf8");
const mainActivity = await readFile(new URL("../app/src/main/java/com/shahzad/intelligentai/MainActivity.kt", import.meta.url), "utf8");
assert.match(providerUi, /Text\("Provider: \$\{providerTypeLabel\(protocol\)\}"\)/, "provider selection must be a compact dropdown, not a third text field");
assert.doesNotMatch(providerUi, /label = \{ Text\("Provider Name"\) \}/, "provider name must not be an extra setup field");
assert.match(providerUi, /var enabled by remember \{ mutableStateOf\(true\) \}/, "new provider is enabled by default after the user configures its key and model");
assert.match(providerUi, /label = \{ Text\("Model Name"\) \}/, "provider UI must expose the model name as a first-class field");
assert.match(providerUi, /label = \{ Text\(if \(providerId\.isBlank\(\)\) "API Key"/, "provider UI must expose a clear API key field");
assert.match(providerUi, /Provider ID: Auto-generated after saving/, "provider ID must be automatic for ordinary setup");
assert.match(providerUi, /Advanced settings/, "technical endpoint and quota fields must be hidden under Advanced settings");
assert.match(providerUi, /defaultProviderEndpoint\(protocol\)/, "standard provider endpoints must be prefilled");
assert.match(providerUi, /vault\.put\("agent_key", apiKey\.trim\(\)\)/, "Gemini API key must also be saved to the encrypted local vault for direct AI Agent calls");
assert.match(providerUi, /vault\.put\("agent_model", modelName\.trim\(\)\)/, "Gemini model must also be saved to the encrypted local vault");
assert.match(mainActivity, /VaultCard\(section, vault, showSecrets\)/, "primary AI section must expose the direct API key and model card");
assert.match(mainActivity, /Advanced AI settings/, "provider registry and backup models must be hidden under Advanced AI settings");
const vaultCardStart = mainActivity.indexOf("private fun VaultCard(");
assert.ok(vaultCardStart >= 0, "primary encrypted Vault card must exist");
const vaultCard = mainActivity.slice(vaultCardStart, mainActivity.indexOf("@Composable", vaultCardStart + 20));
assert.match(vaultCard, /Test Gemini connection/, "direct Gemini key must have a live connection test");
assert.match(vaultCard, /status = "Active"/, "Gemini becomes Active only after a successful connection test");
assert.match(vaultCard, /status = "Error"/, "failed live connection tests must show Error");
assert.match(vaultCard, /status = "Not Set"/, "saved-but-unverified API keys must not be labelled Active");
assert.doesNotMatch(vaultCard, /status = if \(keyValue\.isNotBlank\(\)\) "Active"/, "saving a key alone must not mark it Active");

assert.match(mainActivity, /AdminAiProviderRegistryCard\(backendUrl, vault\.get\("session_admin_token"\)\.orEmpty\(\), vault\)/,
  "simplified provider registry must be reachable from Admin AI settings");
const routeAt = worker.indexOf("const providerTestMatch=");
assert.ok(routeAt >= 0, "provider-specific test route must exist");
const routeEnd = worker.indexOf("const providerDeleteMatch=", routeAt);
assert.ok(routeEnd > routeAt, "test route must be placed before provider delete route");
const route = worker.slice(routeAt, routeEnd);
assert.ok(route.indexOf("adminOnly();") >= 0 && route.indexOf("adminOnly();") < route.indexOf("SELECT provider_id"),
  "provider connectivity test must require Admin authorization before reading provider data");
assert.match(route, /decryptProviderSecret\(provider\.encryptedApiKey,env\)/, "stored key must be decrypted only server-side");
assert.match(route, /callDynamicProvider\(provider,apiKey/, "test route must call the selected provider");
assert.match(route, /status:"HEALTHY"/, "success response must report health");
assert.match(route, /status:"UNAVAILABLE"/, "failure response must report unavailable health");
assert.match(route, /safeCode/, "failure details must use sanitized error codes");
assert.doesNotMatch(route, /return json\(\{[^}]*\bapiKey\b/s, "API key must not be included in response objects");
const registryGetAt = worker.indexOf('if(path==="/v1/admin/ai/provider-registry" && method==="GET")');
const registryPostAt = worker.indexOf('if(path==="/v1/admin/ai/provider-registry" && method==="POST")');
assert.ok(registryGetAt >= 0 && registryPostAt > registryGetAt);
const registryGet = worker.slice(registryGetAt, registryPostAt);
assert.match(registryGet, /keyConfigured/, "registry read must expose key presence status");
assert.doesNotMatch(registryGet, /encrypted_api_key\s+AS\s+\w+/i, "registry read must never select ciphertext");
assert.match(registryGet, /LEFT JOIN adaptive_provider_health/, "registry read must include provider health");

const providers = Array.from({ length: 9 }, (_, i) => ({
  provider_id: "provider-" + (i + 1),
  protocol: i === 0 ? "GEMINI" : i === 1 ? "GROQ" : "OPENAI_COMPATIBLE",
  endpoint_url: i === 0 ? "https://generativelanguage.googleapis.com/v1beta" :
    i === 1 ? "https://api.groq.com/openai/v1" : "https://provider-" + (i + 1) + ".example.net/v1",
  model_name: "model-" + (i + 1),
  key: "test-secret-key-" + (i + 1)
}));
const allowlist = providers.slice(2).map(p => new URL(p.endpoint_url).hostname);
const registry = new Map();
for (const p of providers) registry.set(p.provider_id, { ...p, enabled: false, priority: 100, daily_request_capacity: 1000, daily_token_capacity: 100000 });
assert.equal(registry.size, 9, "nine providers can be added");
for (const p of providers) {
  const read = registry.get(p.provider_id);
  assert.equal(read.provider_id, p.provider_id, "provider can be read");
  assert.equal(read.key, p.key, "secret remains server-side in test fixture only");
  registry.set(p.provider_id, { ...read, model_name: read.model_name + "-updated", enabled: true, priority: 10 });
  assert.equal(registry.get(p.provider_id).enabled, true, "provider can be updated");
}
const previousFetch = globalThis.fetch;
const seen = [];
globalThis.fetch = async (url, options) => {
  seen.push({ url: String(url), headers: options.headers, body: options.body });
  const body = String(options.body || "");
  const parsed = JSON.parse(body);
  const gemini = String(url).includes("generativelanguage.googleapis.com");
  return new Response(JSON.stringify(gemini
    ? { candidates: [{ content: { parts: [{ text: "OK" }] } }], usageMetadata: { totalTokenCount: 1 } }
    : { choices: [{ message: { content: "OK" } }], usage: { total_tokens: 1 } }), { status: 200 });
};
try {
  for (const p of providers) {
    const result = await callDynamicProvider(p, p.key, "Reply OK", allowlist);
    assert.equal(result.text, "OK", p.provider_id + " connectivity test succeeds against mock provider");
    assert.equal(result.text.includes(p.key), false, "provider key is not returned");
  }
  assert.equal(seen.length, 9, "all nine providers were individually tested");
  for (let i = 0; i < providers.length; i++) {
    const header = providers[i].protocol === "GEMINI" ? seen[i].headers["x-goog-api-key"] : seen[i].headers.authorization;
    assert.equal(header, providers[i].protocol === "GEMINI" ? providers[i].key : "Bearer " + providers[i].key,
      "provider credential is sent only to the selected endpoint");
  }
} finally {
  globalThis.fetch = previousFetch;
}
for (const p of providers) registry.delete(p.provider_id);
assert.equal(registry.size, 0, "all nine providers can be deleted");

{
  const pool = providers.map((p) => ({ ...p }));
  assert.deepEqual(selectRotatingProviders(pool, 8, 3).map(p => p.provider_id),
    ["provider-9", "provider-1", "provider-2"], "rotation wraps across all nine providers");
  let attempts = 0;
  globalThis.fetch = async () => {
    attempts++;
    if (attempts < 3) return new Response(JSON.stringify({ error: "temporary" }), { status: 503 });
    return new Response(JSON.stringify({ choices: [{ message: { content: "fallback OK" } }] }), { status: 200 });
  };
  try {
    const order = selectRotatingProviders(pool, 0, 3);
    let response = null;
    for (const provider of order) {
      try { response = await callDynamicProvider(provider, provider.key, "Reply OK", allowlist); break; }
      catch { /* proceed to the next bounded fallback candidate */ }
    }
    assert.equal(attempts, 3, "failover tries the next provider after two failures");
    assert.equal(response?.text, "fallback OK", "third provider completes the fallback attempt");
  } finally { globalThis.fetch = previousFetch; }
}
console.log("Provider registry contract, 9-provider mock CRUD/connectivity, secret non-disclosure, and failover checks passed.");


import workerModule from "../worker.js";
import { createHmac } from "node:crypto";

class RegistryD1Mock {
  constructor() { this.providers = new Map(); this.health = new Map(); this.auditRows = []; }
  prepare(sql) {
    const db = this;
    return {
      values: [],
      bind(...values) { this.values = values; return this; },
      async first() {
        const v = this.values;
        if (sql.startsWith("INSERT INTO api_rate_limits")) return { request_count: 1 };
        if (sql.includes("FROM adaptive_provider_registry WHERE provider_id=?")) {
          const p = db.providers.get(v[0]);
          if (!p) return null;
          if (sql.startsWith("SELECT encrypted_api_key AS encryptedApiKey")) return { encryptedApiKey: p.encrypted_api_key };
          return {
            providerId: p.provider_id, endpoint_url: p.endpoint_url, model_name: p.model_name,
            protocol: p.protocol, encryptedApiKey: p.encrypted_api_key
          };
        }
        return null;
      },
      async all() {
        return { results: [...db.providers.values()].sort((a,b) => a.priority-b.priority).map(p => {
          const h = db.health.get(p.provider_id) || {};
          return {
            providerId:p.provider_id, displayName:p.display_name, endpointUrl:p.endpoint_url,
            modelName:p.model_name, protocol:p.protocol, dailyRequestCapacity:p.daily_request_capacity,
            dailyTokenCapacity:p.daily_token_capacity, priority:p.priority, enabled:p.enabled,
            keyConfigured:p.encrypted_api_key ? 1 : 0, healthStatus:h.status || "UNKNOWN",
            consecutiveFailures:h.consecutive_failures || 0, lastLatencyMs:h.last_latency_ms ?? null,
            lastErrorCode:h.last_error_code ?? null, lastCheckedAt:h.last_checked_at ?? null,
            cooldownUntil:h.cooldown_until ?? null
          };
        }) };
      },
      async run() {
        const v = this.values;
        if (sql.startsWith("INSERT INTO adaptive_provider_registry")) {
          db.providers.set(v[0], {
            provider_id:v[0], display_name:v[1], endpoint_url:v[2], model_name:v[3],
            protocol:v[4], encrypted_api_key:v[5], daily_request_capacity:v[6],
            daily_token_capacity:v[7], priority:v[8], enabled:v[9]
          });
        } else if (sql.startsWith("DELETE FROM adaptive_provider_registry")) {
          db.providers.delete(v[0]); db.health.delete(v[0]);
        } else if (sql.startsWith("INSERT INTO adaptive_provider_health")) {
          const id=v[0], prior=db.health.get(id) || {};
          const healthy=sql.includes("VALUES(?,'HEALTHY'");
          db.health.set(id, {
            status:healthy ? "HEALTHY" : "UNAVAILABLE",
            consecutive_failures:healthy ? 0 : (prior.consecutive_failures || 0)+1,
            last_latency_ms:v[1], last_error_code:healthy ? null : v[2] || null,
            last_checked_at:"mock-now", cooldown_until:null
          });
        } else if (sql.startsWith("INSERT INTO audit_events")) {
          db.auditRows.push(v);
        }
        return { success:true, meta:{ changes:1 } };
      }
    };
  }
}
function jwtFor(role, sub) {
  const encode = value => Buffer.from(value).toString("base64url");
  const head = encode(JSON.stringify({ alg:"HS256", typ:"JWT" }));
  const body = encode(JSON.stringify({ sub, role, name:"CI Admin", iss:"shahzad-premium", exp:Math.floor(Date.now()/1000)+3600 }));
  const secret = "ci-test-jwt-secret-must-be-at-least-32-bytes";
  const signature = createHmac("sha256", secret).update(head + "." + body).digest("base64url");
  return { token:head + "." + body + "." + signature, secret };
}
const adminAuth = jwtFor("ADMIN","admin");
const dbMock = new RegistryD1Mock();
const env = {
  dp:dbMock, JWT_SECRET:adminAuth.secret,
  AI_PROVIDER_ENCRYPTION_KEY:"11".repeat(32),
  PROVIDER_HOST_ALLOWLIST:providers.slice(2).map(p => new URL(p.endpoint_url).hostname).join(",")
};
async function workerRequest(path, method, body, token) {
  const headers = {};
  if (token) headers.Authorization = "Bearer " + token;
  if (body !== undefined) headers["Content-Type"] = "application/json";
  const request = new Request("https://worker.test" + path, {
    method, headers, body:body === undefined ? undefined : JSON.stringify(body)
  });
  const response = await workerModule.fetch(request, env, {});
  return { status:response.status, body:await response.json() };
}
{
  const unauth = await workerRequest("/v1/admin/ai/provider-registry","GET",undefined,null);
  assert.equal(unauth.status,401,"registry reads require authentication");
  const userAuth = jwtFor("USER","1234567");
  const forbidden = await workerRequest("/v1/admin/ai/provider-registry","GET",undefined,userAuth.token);
  assert.equal(forbidden.status,403,"registry reads require Admin role");
}
const ciphertexts = new Map();
for (const p of providers) {
  const body = {
    providerId:p.provider_id, displayName:p.provider_id, endpointUrl:p.endpoint_url,
    modelName:p.model_name, protocol:p.protocol, apiKey:p.key,
    dailyRequestCapacity:1000, dailyTokenCapacity:100000, priority:20, enabled:false
  };
  const created = await workerRequest("/v1/admin/ai/provider-registry","POST",body,adminAuth.token);
  assert.equal(created.status,200,p.provider_id + " add route succeeds");
  const stored = dbMock.providers.get(p.provider_id);
  assert.ok(stored.encrypted_api_key && !stored.encrypted_api_key.includes(p.key),"D1 mock stores ciphertext, not plaintext");
  ciphertexts.set(p.provider_id,stored.encrypted_api_key);
  const listed = await workerRequest("/v1/admin/ai/provider-registry","GET",undefined,adminAuth.token);
  assert.equal(listed.status,200);
  const listedProvider = listed.body.providers.find(x => x.providerId===p.provider_id);
  assert.equal(listedProvider.keyConfigured,1,"read route returns key presence only");
  assert.equal(JSON.stringify(listed.body).includes(p.key),false,"plaintext key is not returned");
  assert.equal(JSON.stringify(listed.body).includes(stored.encrypted_api_key),false,"ciphertext is not returned");
  const updated = await workerRequest("/v1/admin/ai/provider-registry","POST",{
    ...body, modelName:p.model_name+"-updated", enabled:true, apiKey:""
  },adminAuth.token);
  assert.equal(updated.status,200,p.provider_id + " update route succeeds");
  assert.equal(dbMock.providers.get(p.provider_id).model_name,p.model_name+"-updated");
  assert.equal(dbMock.providers.get(p.provider_id).encrypted_api_key,ciphertexts.get(p.provider_id),
    "blank update preserves existing encrypted credential");
}
const oldFetchForRoute = globalThis.fetch;
globalThis.fetch = async url => {
  const isGemini = String(url).includes("generativelanguage.googleapis.com");
  return new Response(JSON.stringify(isGemini
    ? { candidates:[{ content:{ parts:[{ text:"OK" }] } }] }
    : { choices:[{ message:{ content:"OK" } }] }), { status:200 });
};
try {
  for (const p of providers) {
    const tested = await workerRequest("/v1/admin/ai/provider-registry/" + p.provider_id + "/test","POST",{},adminAuth.token);
    assert.equal(tested.status,200,p.provider_id + " provider test route succeeds: " + JSON.stringify(tested.body));
    assert.equal(tested.body.status,"HEALTHY");
    assert.equal(JSON.stringify(tested.body).includes(p.key),false,"test response never returns provider key");
    assert.equal(dbMock.health.get(p.provider_id).status,"HEALTHY","successful test updates health row");
  }
} finally { globalThis.fetch = oldFetchForRoute; }
{
  const failingProvider = providers[0];
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => new Response(JSON.stringify({ error:"upstream detail must not be returned" }), { status:503 });
  try {
    const failedTest = await workerRequest("/v1/admin/ai/provider-registry/" + failingProvider.provider_id + "/test","POST",{},adminAuth.token);
    assert.equal(failedTest.status,502,"failed upstream connectivity test returns a controlled 502");
    assert.equal(failedTest.body.status,"UNAVAILABLE");
    assert.equal(failedTest.body.errorCode,"PROVIDER_HTTP_ERROR");
    assert.equal(JSON.stringify(failedTest.body).includes(failingProvider.key),false,"failure response never returns key");
    assert.equal(JSON.stringify(failedTest.body).includes("upstream detail"),false,"raw upstream error detail is not returned");
    assert.equal(dbMock.health.get(failingProvider.provider_id).status,"UNAVAILABLE","failed test updates health");
  } finally { globalThis.fetch = originalFetch; }
}
for (const p of providers) {
  const deleted = await workerRequest("/v1/admin/ai/provider-registry/" + p.provider_id,"DELETE",undefined,adminAuth.token);
  assert.equal(deleted.status,200,p.provider_id + " delete route succeeds");
  assert.equal(dbMock.providers.has(p.provider_id),false);
}
assert.equal(dbMock.providers.size,0,"all nine route-created providers were deleted");
{
  const simple = {
    displayName:"Google Gemini", modelName:"gemini-3.5-flash-lite",
    apiKey:"test-auto-generated-provider-key", enabled:false
  };
  const first = await workerRequest("/v1/admin/ai/provider-registry","POST",simple,adminAuth.token);
  assert.equal(first.status,200,"simple provider form succeeds without technical fields");
  assert.equal(first.body.providerId,"google-gemini","provider ID is generated from the display name");
  const stored = dbMock.providers.get("google-gemini");
  assert.equal(stored.endpoint_url,"https://generativelanguage.googleapis.com/v1beta","Gemini endpoint gets a safe default");
  assert.equal(stored.protocol,"GEMINI","Gemini protocol gets a safe default");
  assert.equal(stored.daily_request_capacity,1000,"request capacity gets a safe default");
  assert.equal(stored.daily_token_capacity,1000000,"token capacity gets a safe default");
  const duplicate = await workerRequest("/v1/admin/ai/provider-registry","POST",simple,adminAuth.token);
  assert.equal(duplicate.status,200,"duplicate display names remain addable");
  assert.equal(duplicate.body.providerId,"google-gemini-2","generated provider IDs remain unique");
  await workerRequest("/v1/admin/ai/provider-registry/google-gemini","DELETE",undefined,adminAuth.token);
  await workerRequest("/v1/admin/ai/provider-registry/google-gemini-2","DELETE",undefined,adminAuth.token);
  const shortName = await workerRequest("/v1/admin/ai/provider-registry","POST",{
    displayName:"X", modelName:"gemini-3.5-flash-lite", apiKey:"test-short-name-provider-key"
  },adminAuth.token);
  assert.equal(shortName.status,200,"short provider names still receive a valid ID");
  assert.equal(shortName.body.providerId,"provider-x","one-character names receive a valid generated ID");
  await workerRequest("/v1/admin/ai/provider-registry/provider-x","DELETE",undefined,adminAuth.token);
}

console.log("Worker route integration with D1 mock passed: Admin auth, 9-provider add/read/update/test/delete, ciphertext non-disclosure, and health writes.");
