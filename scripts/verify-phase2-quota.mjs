import assert from "node:assert/strict";
import { QuotaCoordinator } from "../quota-coordinator.js";
import { validateProviderEndpoint, selectRotatingProviders, validateAiAttachment } from "../dynamic-ai-router.js";
import { callWorkersAiProvider } from "../workers-ai-provider.js";

class MockStorage {
  constructor() { this.values = new Map(); this.queue = Promise.resolve(); }
  async transaction(callback) {
    const run = this.queue.then(() => callback({
      get: async key => this.values.get(key),
      put: async (key, value) => { this.values.set(key, structuredClone(value)); },
      delete: async key => this.values.delete(key),
      list: async ({ prefix = "", limit = 1000 } = {}) =>
        [...this.values.entries()].filter(([key]) => key.startsWith(prefix)).slice(0, limit)
    }));
    this.queue = run.catch(() => undefined);
    return run;
  }
  async list({ prefix = "", limit = 1000 } = {}) {
    return new Map([...this.values.entries()].filter(([key]) => key.startsWith(prefix)).slice(0, limit));
  }
  async setAlarm() {}
  async deleteAll() { this.values.clear(); }
}

function makeCoordinator() {
  const storage = new MockStorage();
  return { coordinator: new QuotaCoordinator({ storage }, {}), storage };
}
async function post(coordinator, body) {
  const response = await coordinator.fetch(new Request("https://quota.test/", {
    method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body)
  }));
  return { status: response.status, body: await response.json() };
}
function userRequest(category, requestId, totalCapacity = 1000, activeUsers = 1, quotaCapEnabled = true, overrideLimit = 30) {
  return { op: "reserve-user", dayKey: "2026-12-08", userId: "1234567", category, requestId, totalCapacity, activeUsers, quotaCapEnabled, overrideLimit };
}

for (const [category, cap] of [["MAIN_AI", 30], ["CHAT_SUMMARIZE", 16], ["OTHER_TOOLS", 20]]) {
  const { coordinator } = makeCoordinator();
  for (let i = 0; i < cap; i++) {
    const result = await post(coordinator, userRequest(category, category + "-" + i));
    assert.equal(result.status, 200, category + " request " + i + " should pass");
  }
  const blocked = await post(coordinator, userRequest(category, category + "-over"));
  assert.equal(blocked.status, 429, category + " hard ceiling should block the next request");
}

{
  const { coordinator } = makeCoordinator();
  for (let i = 0; i < 2; i++) assert.equal((await post(coordinator, userRequest("MAIN_AI", "equal-" + i, 8, 4))).status, 200);
  assert.equal((await post(coordinator, userRequest("MAIN_AI", "equal-over", 8, 4))).status, 429);
}
{
  const { coordinator } = makeCoordinator();
  for (let i = 0; i < 5; i++) assert.equal((await post(coordinator, userRequest("MAIN_AI", "override-" + i, 8, 4, false, 5))).status, 200);
  assert.equal((await post(coordinator, userRequest("MAIN_AI", "override-over", 8, 4, false, 5))).status, 429);
}
{
  const { coordinator } = makeCoordinator();
  const request = userRequest("MAIN_AI", "idempotent-1");
  const first = await post(coordinator, request);
  const second = await post(coordinator, request);
  assert.equal(first.body.usage, 1);
  assert.equal(second.body.usage, 1);
  assert.equal(second.body.duplicate, true);
}
{
  const { coordinator } = makeCoordinator();
  const results = await Promise.all(Array.from({ length: 10 }, (_, i) =>
    post(coordinator, userRequest("MAIN_AI", "parallel-" + i, 3, 1))));
  assert.equal(results.filter(x => x.status === 200).length, 3, "atomic concurrent reservations must not exceed equal share");
}
{
  const { coordinator } = makeCoordinator();
  const base = { op: "reserve-provider", dayKey: "2026-12-08", providerId: "gemini-main", capacity: 10, tokenCapacity: 100 };
  assert.equal((await post(coordinator, { ...base, requestId: "provider-1", estimatedTokens: 60 })).status, 200);
  assert.equal((await post(coordinator, { ...base, requestId: "provider-2", estimatedTokens: 50 })).status, 429);
  await post(coordinator, { op: "release-provider", dayKey: "2026-12-08", providerId: "gemini-main", requestId: "provider-1" });
  assert.equal((await post(coordinator, { ...base, requestId: "provider-3", estimatedTokens: 50 })).status, 200);
  const committed = await post(coordinator, { op: "commit-provider", dayKey: "2026-12-08", providerId: "gemini-main", requestId: "provider-3", tokens: 40 });
  assert.equal(committed.body.committed, true);
  assert.equal((await post(coordinator, { ...base, requestId: "provider-4", estimatedTokens: 61 })).status, 429);
}

assert.equal(validateProviderEndpoint("https://generativelanguage.googleapis.com/v1beta", "GEMINI").hostname, "generativelanguage.googleapis.com");
assert.equal(validateProviderEndpoint("https://api.x.ai/v1", "XAI").hostname, "api.x.ai");
for (const [url, protocol, allowlist] of [
  ["http://api.x.ai", "XAI", []],
  ["https://api.groq.com/openai/v1", "GROQ", []],
  ["https://api.openai.com/v1", "OPENAI_COMPATIBLE", ["api.openai.com"]],
  ["https://custom-provider.net", "CUSTOM", ["custom-provider.net"]],
  ["https://127.0.0.1", "XAI", []],
  ["https://user:pass@api.x.ai", "XAI", []],
  ["https://api.x.ai/v1?token=leak", "XAI", []]
]) assert.throws(() => validateProviderEndpoint(url, protocol, allowlist));

{
  const { coordinator, storage } = makeCoordinator();
  const base = { op: "reserve-provider", dayKey: "2026-12-08", providerId: "expiry-test", capacity: 1, tokenCapacity: 100 };
  await post(coordinator, { ...base, requestId: "stale-provider", estimatedTokens: 70 });
  const staleKey = "pr:stale-provider:expiry-test";
  const stale = storage.values.get(staleKey);
  storage.values.set(staleKey, { ...stale, createdAt: Date.now() - 61000 });
  storage.values.set("meta:providerCleanupAt", 0);
  const fresh = await post(coordinator, { ...base, requestId: "fresh-provider", estimatedTokens: 70 });
  assert.equal(fresh.status, 200, "abandoned reservations must release request and token capacity");
}

{
  const { coordinator } = makeCoordinator();
  const first = await post(coordinator, { op: "next-provider-offset", dayKey: "2026-12-08" });
  const second = await post(coordinator, { op: "next-provider-offset", dayKey: "2026-12-08" });
  const third = await post(coordinator, { op: "next-provider-offset", dayKey: "2026-12-08" });
  assert.deepEqual([first.body.offset, second.body.offset, third.body.offset], [0, 1, 2]);
}
{
  const pool = Array.from({ length: 2 }, (_, index) => ({ providerId: "provider-" + index }));
  const primaryOrder = Array.from({ length: pool.length }, (_, offset) => selectRotatingProviders(pool, offset, 2)[0].providerId);
  assert.equal(new Set(primaryOrder).size, 2, "both supported providers must receive a primary turn");
  assert.deepEqual(selectRotatingProviders(pool, 1, 2).map(x => x.providerId), ["provider-1", "provider-0"]);
  assert.equal(selectRotatingProviders(pool, 0, 3).length, 2, "fallback attempts remain bounded by available providers");
}
for (const [url, protocol, allowlist] of [
  ["https://api.x.ai:8443/v1", "XAI", []],
  ["https://0177.0.0.1", "XAI", []],
  ["https://2130706433", "XAI", []],
  ["https://api.x.ai./v1", "XAI", []]
]) assert.throws(() => validateProviderEndpoint(url, protocol, allowlist));

{
  const pdf = btoa("%PDF-1.7 test document");
  const accepted = validateAiAttachment("application/pdf", pdf, 1024);
  assert.equal(accepted.mimeType, "application/pdf");
  assert.throws(() => validateAiAttachment("text/html", pdf, 1024));
  assert.throws(() => validateAiAttachment("image/png", pdf, 1024));
  assert.throws(() => validateAiAttachment("application/pdf", "%%%not-base64%%%", 1024));
}

{
  const calls = [];
  const result = await callWorkersAiProvider({
    async run(model, input) {
      calls.push({ model, input });
      return { response: "READY", usage: { total_tokens: 44 } };
    }
  }, "@cf/meta/llama-3.3-70b-instruct-fp8-fast", "What is Pakistan?");
  assert.equal(result.text, "READY");
  assert.equal(result.tokens, 44);
  assert.equal(calls[0].model, "@cf/meta/llama-3.3-70b-instruct-fp8-fast");
  assert.equal(calls[0].input.messages.at(-1).content, "What is Pakistan?");
  await assert.rejects(
    () => callWorkersAiProvider(null, "@cf/meta/llama-3.3-70b-instruct-fp8-fast", "test"),
    /CLOUDFLARE_AI_BINDING_MISSING/
  );
  await assert.rejects(
    () => callWorkersAiProvider({ run: async () => ({ response: " " }) }, "@cf/meta/llama-3.3-70b-instruct-fp8-fast", "test"),
    /CLOUDFLARE_AI_EMPTY_RESPONSE/
  );
}

console.log("Phase 2 quota/router/Workers AI checks passed.");
