import assert from "node:assert/strict";

const base = String(process.env.PREVIEW_BASE_URL || "https://shahzad-labs-phase2-preview.myrules3377.workers.dev").replace(/\/$/, "");
assert.equal(new URL(base).hostname, "shahzad-labs-phase2-preview.myrules3377.workers.dev", "Five-pass smoke must target isolated Preview only");

async function request(path, method = "GET", body) {
  const started = performance.now();
  const response = await fetch(base + path, {
    method,
    headers: body === undefined ? {} : { "content-type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
    redirect: "error",
    signal: AbortSignal.timeout(10000)
  });
  const elapsedMs = Number((performance.now() - started).toFixed(1));
  const rawBody = await response.text();
  let data = {};
  try { data = JSON.parse(rawBody); } catch {}
  return { status: response.status, elapsedMs, data, rawBody: rawBody.slice(0, 600) };
}

const healthTimes = [];
for (let pass = 1; pass <= 5; pass++) {
  const health = await request("/health");
  assert.equal(health.status, 200, `Pass ${pass}: Preview health HTTP status; response=${health.rawBody}`);
  assert.equal(health.data.ok, true, `Pass ${pass}: Preview health payload`);
  assert.equal(health.data.database, "D1", `Pass ${pass}: D1 connectivity`);
  healthTimes.push(health.elapsedMs);

  const appBuilder = await request("/v1/app-builder/status");
  assert.equal(appBuilder.status, 401, `Pass ${pass}: App Builder must reject unauthenticated access`);

  const research = await request("/v1/research", "POST", { query: "preview security smoke" });
  assert.equal(research.status, 401, `Pass ${pass}: research must reject unauthenticated access`);
}

const sorted = [...healthTimes].sort((a, b) => a - b);
const medianMs = sorted[2];
console.log(JSON.stringify({
  pass: true,
  target: "isolated Preview Worker only",
  rounds: 5,
  checksPerRound: 3,
  healthLatencyMs: healthTimes,
  medianHealthLatencyMs: medianMs,
  maxHealthLatencyMs: Math.max(...healthTimes),
  performanceScope: "Worker /health round-trip only; not Android cold-start, rendering, or end-user network performance"
}, null, 2));
