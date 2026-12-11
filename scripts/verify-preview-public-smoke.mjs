import assert from "node:assert/strict";

const base = (process.env.PREVIEW_WORKER_URL || "https://shahzad-labs-phase2-preview.myrules3377.workers.dev").replace(/\/$/, "");
const health = await fetch(base + "/health", { redirect: "error" });
assert.equal(health.status, 200, "isolated Preview Worker health route must be reachable");
const healthBody = await health.json();
assert.equal(healthBody.ok, true, "Preview D1 health check must pass");
assert.equal(healthBody.database, "D1");
assert.equal(healthBody.schemaReady, true, "Preview D1 must include every table required by chat history");
assert.equal(healthBody.schema?.adminChatReplies, true, "Preview admin_chat_replies migration must be applied");

const status = await fetch(base + "/v1/app-builder/status", { method: "GET", redirect: "error" });
assert.equal(status.status, 401, "App Builder capability status must require authentication");

const research = await fetch(base + "/v1/research", {
  method: "POST",
  headers: { "content-type": "application/json" },
  body: JSON.stringify({ query: "public test query" }),
  redirect: "error"
});
assert.equal(research.status, 401, "public research endpoint must require authentication");

console.log(JSON.stringify({
  pass: true,
  health: "PASS",
  chatHistorySchema: "PASS",
  appBuilderAuthRequired: true,
  researchAuthRequired: true
}));
