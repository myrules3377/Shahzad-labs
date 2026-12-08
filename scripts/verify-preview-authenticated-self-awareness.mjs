import assert from "node:assert/strict";

const BASE = "https://shahzad-labs-phase2-preview.myrules3377.workers.dev";
const adminToken = process.env.PREVIEW_ADMIN_TOKEN;
const userToken = process.env.PREVIEW_TEST_USER_TOKEN;
const userId = process.env.PREVIEW_TEST_USER_ID;

for (const [name, value] of Object.entries({
  PREVIEW_ADMIN_TOKEN: adminToken,
  PREVIEW_TEST_USER_TOKEN: userToken,
  PREVIEW_TEST_USER_ID: userId
})) {
  if (!value) throw new Error("Missing required GitHub Secret/Variable: " + name);
}
if (!/^\d{7}$/.test(userId)) throw new Error("PREVIEW_TEST_USER_ID must be exactly 7 digits.");

async function request(path, options = {}) {
  const headers = { accept: "application/json" };
  if (options.token) headers.authorization = "Bearer " + options.token;
  if (options.body !== undefined) headers["content-type"] = "application/json";
  const response = await fetch(BASE + path, {
    method: options.method || "GET",
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
    redirect: "error"
  });
  const raw = await response.text();
  let data = {};
  try {
    data = raw ? JSON.parse(raw) : {};
  } catch {
    throw new Error((options.method || "GET") + " " + path + ": expected JSON (HTTP " + response.status + ")");
  }
  return { status: response.status, data };
}
function expectStatus(result, status, label) {
  assert.equal(result.status, status, label + ": expected HTTP " + status + ", got " + result.status + "; response=" + JSON.stringify(result.data));
}
function expect(condition, message) {
  assert.ok(condition, message);
}

let testProfileMayExist = false;
const results = [];
const cleanupErrors = [];
const adminProfilePath = "/v1/admin/users/" + userId + "/self-awareness";

try {
  expectStatus(await request("/v1/admin/self-awareness/policy"), 401, "Unauthenticated Admin policy read");
  results.push("401 unauthenticated Admin access");

  expectStatus(await request("/v1/admin/self-awareness/policy", { token: userToken }), 403, "Normal user denied Admin policy read");
  results.push("403 normal user denied Admin access");

  const policyResult = await request("/v1/admin/self-awareness/policy", { token: adminToken });
  expectStatus(policyResult, 200, "Admin policy read");
  const activePolicy = policyResult.data.policy;
  expect(Array.isArray(activePolicy && activePolicy.allowedFields), "Admin policy must expose allowedFields array.");
  expect(policyResult.data.enabled === true, "Preview Self-Awareness master switch must be ON before E2E.");

  // Only test fields explicitly permitted by the currently active policy.
  const syntheticValues = {
    likes: "E2E synthetic preference: science",
    listensTo: "E2E synthetic audio preference",
    dislikes: "E2E synthetic preference for consent-flow verification",
    communicationPreferences: "E2E synthetic concise explanations",
    learningPreferences: "E2E synthetic step-by-step learning",
    interests: "E2E synthetic software testing",
    selfDescription: "E2E-only synthetic profile; not a real personal description"
  };
  const allowedTestFields = activePolicy.allowedFields.filter((field) =>
    Object.prototype.hasOwnProperty.call(syntheticValues, field)
  );
  expect(allowedTestFields.length >= 2,
    "Active policy must allow at least two recognized E2E fields. Currently allowed: " + JSON.stringify(originalPolicy.allowedFields));
  const syntheticFields = {};
  for (const field of allowedTestFields) syntheticFields[field] = syntheticValues[field];

  // Never erase pre-existing data: refuse to run unless this dedicated Preview account is clean.
  const hiddenUser = await request("/v1/self-awareness", { token: userToken });
  expectStatus(hiddenUser, 200, "Dedicated Preview test-user profile preflight");
  expect(hiddenUser.data.profile === null && hiddenUser.data.consentRequired === true,
    "Safety stop: test account already has a profile or consent state. Use a fresh dedicated Preview test account; no profile was changed.");

  const hiddenAdmin = await request(adminProfilePath, { token: adminToken });
  expectStatus(hiddenAdmin, 200, "Admin view before user consent");
  expect(hiddenAdmin.data.consented === false && hiddenAdmin.data.profile === null,
    "Admin must not see profile before explicit consent.");
  results.push("consent-hidden profile verified for user and Admin");

  // Mark cleanup before the write: even a lost/invalid response may follow a successful server-side save.
  testProfileMayExist = true;
  const consented = await request("/v1/self-awareness", {
    token: userToken,
    method: "PUT",
    body: { consent: true, fields: syntheticFields }
  });
  expectStatus(consented, 200, "User explicitly consents and saves policy-allowed synthetic fields");
  expect(consented.data.saved === true, "User profile save did not confirm saved=true.");

  const userView = await request("/v1/self-awareness", { token: userToken });
  const adminView = await request(adminProfilePath, { token: adminToken });
  expectStatus(userView, 200, "Consented user profile read");
  expectStatus(adminView, 200, "Admin view after consent");
  expect(adminView.data.consented === true && adminView.data.profile !== null,
    "Admin should see profile after explicit consent.");
  assert.deepEqual(userView.data.profile.fields, adminView.data.profile.fields,
    "User and Admin must receive exactly matching profile fields.");
  for (const [field, value] of Object.entries(syntheticFields)) {
    expect(userView.data.profile.fields[field] === value, "Expected synthetic field " + field + " to be saved.");
  }
  results.push("consented user/Admin fields match; tested only active-policy allowed fields");

  results.push("policy-purge mutation deliberately not run: Worker policy updates purge fields across all Preview profiles");

  const revoked = await request("/v1/self-awareness", { token: userToken, method: "DELETE" });
  expectStatus(revoked, 200, "User revokes consent");
  testProfileMayExist = false;
  expect(revoked.data.deleted === true && revoked.data.consentRevoked === true,
    "Consent revoke did not confirm profile deletion.");

  const userAfterRevoke = await request("/v1/self-awareness", { token: userToken });
  const adminAfterRevoke = await request(adminProfilePath, { token: adminToken });
  expectStatus(userAfterRevoke, 200, "User profile after revoke");
  expectStatus(adminAfterRevoke, 200, "Admin profile after revoke");
  expect(userAfterRevoke.data.profile === null && userAfterRevoke.data.consentRequired === true,
    "User profile remains after revoke.");
  expect(adminAfterRevoke.data.consented === false && adminAfterRevoke.data.profile === null,
    "Admin can still see profile after revoke.");
  results.push("consent revoke deleted profile for both user and Admin");
} finally {
  // Cleanup only the profile created by this run; pre-existing profiles are never deleted.
  if (testProfileMayExist) {
    try {
      const cleanup = await request("/v1/self-awareness", { token: userToken, method: "DELETE" });
      expectStatus(cleanup, 200, "Failure cleanup: revoke consent and delete dedicated test profile");
      testProfileMayExist = false;
      results.push("test profile deleted by failure cleanup");
    } catch (error) {
      cleanupErrors.push("Test-profile cleanup failed: " + String(error));
    }
  }
}

if (cleanupErrors.length) throw new Error(cleanupErrors.join("\n"));
console.log(JSON.stringify({ pass: true, environment: "isolated Preview Worker", policyPurge: "NOT RUN (global Preview profile mutation intentionally excluded)", checks: results }, null, 2));
