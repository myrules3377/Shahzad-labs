import assert from "node:assert/strict";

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
  userId: "9000001",
  displayName: "Preview Disposable E2E",
  gender: "Prefer not to say",
  password: "Preview-E2E-Disposable-2026!",
  publicKey: "PREVIEW_E2E_PUBLIC_KEY_" + "x".repeat(180)
};

const registration = await request("/v1/auth/register", "POST", user);
assert.ok([201, 409].includes(registration.status), "Synthetic account must be newly created or already exist from a prior interrupted E2E run");
if (registration.status === 409) assert.match(String(registration.data.error || ""), /already registered/i);

const login = await request("/v1/auth/login", "POST", {
  userId: user.userId,
  password: user.password
});
assert.equal(login.status, 200, "Disposable Preview account login must succeed");
assert.ok(login.data.accessToken, "Login must issue an access token");
assert.equal(login.data.user.userId, user.userId);

const missingToken = await request("/v1/policy/status");
assert.equal(missingToken.status, 401, "Protected endpoint must reject missing bearer token");

const invalidToken = await request("/v1/policy/status", "GET", undefined, "not.a.valid.token");
assert.equal(invalidToken.status, 401, "Protected endpoint must reject malformed token");

const authenticated = await request("/v1/policy/status", "GET", undefined, login.data.accessToken);
assert.equal(authenticated.status, 200, "Valid authenticated Preview request must pass");
assert.ok(typeof authenticated.data.version === "number");

const forbiddenAdmin = await request("/v1/admin/config", "GET", undefined, login.data.accessToken);
assert.equal(forbiddenAdmin.status, 403, "Normal user token must not access Admin configuration");

console.log(JSON.stringify({
  pass: true,
  target: "isolated Preview Worker",
  syntheticAccountId: user.userId,
  registration: registration.status === 201 ? "CREATED" : "REUSED_AFTER_PRIOR_RUN",
  login: "PASS",
  missingTokenRejected: "PASS",
  malformedTokenRejected: "PASS",
  authenticatedRequest: "PASS",
  normalUserAdminAccess: "403_FORBIDDEN"
}, null, 2));
