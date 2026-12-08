import assert from "node:assert/strict";
import { randomInt } from "node:crypto";

const base = String(process.env.PREVIEW_BASE_URL || "").replace(/\/$/, "");
assert.match(base, /^https:\/\/shahzad-labs-phase2-preview\.myrules3377\.workers\.dev$/, "E2E must target the isolated Preview Worker only");

async function request(path, method = "GET", body, token) {
  const response = await fetch(base + path, {
    method,
    headers: {
      ...(body === undefined ? {} : { "Content-Type": "application/json" }),
      ...(token ? { Authorization: "Bearer " + token } : {})
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    redirect: "error",
    signal: AbortSignal.timeout(15000)
  });
  return { status: response.status, data: await response.json().catch(() => ({})) };
}

const health = await request("/health");
assert.equal(health.status, 200, "Preview health must be healthy");
assert.equal(health.data.ok, true);
assert.equal(health.data.database, "D1");

const user = {
  userId: String(randomInt(1000000, 9999999)),
  displayName: "Preview Disposable E2E",
  gender: "Prefer not to say",
  password: "Preview-E2E-Disposable-2026!",
  publicKey: "PREVIEW_E2E_PUBLIC_KEY_" + "x".repeat(180)
};

const registration = await request("/v1/auth/register", "POST", user);
assert.equal(registration.status, 201, "Each E2E run must create a fresh synthetic account");

let cleanupStatus = "NOT_RUN";
// Registration already returns a valid token. Keep it for finally-cleanup even if
// the separate login assertion fails midway through this E2E run.
let loginToken = registration.data.accessToken || "";
try {
assert.ok(loginToken, "Registration must issue a cleanup-capable access token");
const login = await request("/v1/auth/login", "POST", {
  userId: user.userId,
  password: user.password
});
assert.equal(login.status, 200, "Disposable Preview account login must succeed");
loginToken = login.data.accessToken;
assert.ok(login.data.accessToken, "Login must issue an access token");
assert.equal(login.data.user.userId, user.userId);

// Per-account login limiter: the successful login above is request 1.
// Seven wrong-password attempts (requests 2–8) remain authentication failures;
// request 9 must be throttled. The per-IP limit of 10 is not reached.
for (let attempt = 1; attempt <= 7; attempt++) {
  const rejected = await request("/v1/auth/login", "POST", {
    userId: user.userId,
    password: "Definitely-Wrong-Preview-Password!"
  });
  assert.equal(rejected.status, 401, "Wrong password attempt " + attempt + " must remain 401");
}
const throttledLogin = await request("/v1/auth/login", "POST", {
  userId: user.userId,
  password: "Definitely-Wrong-Preview-Password!"
});
assert.equal(throttledLogin.status, 429, "Ninth account login attempt must be rate-limited");

// Chat and channel features are deliberately OFF by default. Invalid payloads
// ensure this test cannot create a resource if a flag is unexpectedly enabled.
const channelsOff = await request("/v1/channels", "POST", { name: "", description: "" }, login.data.accessToken);
assert.equal(channelsOff.status, 403, "Channels must stay disabled by default");
const groupsOff = await request("/v1/chats", "POST", { memberIds: [], name: "" }, login.data.accessToken);
assert.equal(groupsOff.status, 403, "Chat/group creation must stay disabled by default");

const missingToken = await request("/v1/policy/status");
assert.equal(missingToken.status, 401, "Protected endpoint must reject missing bearer token");

const invalidToken = await request("/v1/policy/status", "GET", undefined, "not.a.valid.token");
assert.equal(invalidToken.status, 401, "Protected endpoint must reject malformed token");

const authenticated = await request("/v1/policy/status", "GET", undefined, login.data.accessToken);
assert.equal(authenticated.status, 200, "Valid authenticated Preview request must pass");
assert.ok(typeof authenticated.data.version === "number");

const forbiddenAdmin = await request("/v1/admin/config", "GET", undefined, login.data.accessToken);
assert.equal(forbiddenAdmin.status, 403, "Normal user token must not access Admin configuration");

const restrictedAudit = await request("/v1/security/audit/membership-leaves", "POST", {
  scope: "GROUP", resourceId: "synthetic-group-123", purpose: "abuse_investigation", requestId: "preview-audit-test-0001"
}, login.data.accessToken);
assert.equal(restrictedAudit.status, 403, "Normal users must not access restricted membership audit records");


} finally {
  if (loginToken) {
    const cleanup = await request("/v1/preview/e2e/cleanup", "POST", { userId: user.userId }, loginToken);
    assert.equal(cleanup.status, 200, "Synthetic Preview account must be deleted after E2E");
    assert.equal(cleanup.data.cleaned, true);
    cleanupStatus = "PASS";
  }
}

console.log(JSON.stringify({
  pass: true,
  target: "isolated Preview Worker",
  syntheticAccountId: "redacted",
  registration: "CREATED",
  cleanup: cleanupStatus,
  login: "PASS",
  missingTokenRejected: "PASS",
  malformedTokenRejected: "PASS",
  authenticatedRequest: "PASS",
  normalUserAdminAccess: "403_FORBIDDEN"
}, null, 2));
