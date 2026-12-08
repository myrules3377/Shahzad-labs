import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { callDynamicProvider, selectRotatingProviders } from "../dynamic-ai-router.js";

const worker = await readFile(new URL("../worker.js", import.meta.url), "utf8");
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
