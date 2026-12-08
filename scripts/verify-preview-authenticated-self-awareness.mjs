import assert from "node:assert/strict";

const BASE = "https://shahzad-labs-phase2-preview.myrules3377.workers.dev";
const adminToken = process.env.PREVIEW_ADMIN_TOKEN;
const userToken = process.env.PREVIEW_TEST_USER_TOKEN;
const userId = process.env.PREVIEW_TEST_USER_ID;

for (const [name, value] of Object.entries({ PREVIEW_ADMIN_TOKEN: adminToken, PREVIEW_TEST_USER_TOKEN: userToken, PREVIEW_TEST_USER_ID: userId })) {
  if (!value) throw new Error(`Missing required environment value: ${name}`);
}
if (!/^\d{7}$/.test(userId)) throw new Error("PREVIEW_TEST_USER_ID must be exactly 7 digits.");
if (process.env.PREVIEW_E2E_ALLOW_POLICY_PURGE !== "true") {
  throw new Error("Policy-purge test not explicitly approved. Set PREVIEW_E2E_ALLOW_POLICY_PURGE=true via the manual workflow input.");
}

async function request(path, { token, method = "GET", body } = {}) {
  const headers = { accept: "application/json" };
  if (token) headers.authorization = `Bearer ${token}`;
  if (body !== undefined) headers["content-type"] = "application/json";
  const response = await fetch(`${BASE}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    redirect: "error"
  });
  const raw = await response.text();
  let data = {};
  try { data = raw ? JSON.parse(raw) : {}; } catch { throw new Error(`${method} ${path}: expected JSON response (HTTP ${response.status})`); }
  return { status: response.status, data };
}
function expectStatus(result, status, label) {
  assert.equal(result.status, status, `${label}: expected HTTP ${status}, got ${result.status}; response=${JSON.stringify(result.data)}`);
}
function expect(condition, message) {
  assert.ok(condition, message);
}

let originalPolicy;
let originalEnabled;
let policyChanged = false;
const results = [];

try {
  const noAuth = await request("/v1/admin/self-awareness/policy");
  expectStatus(noAuth, 401, "Unauthenticated Admin policy read");
  results.push("401 unauthenticated Admin access");

  const userAdmin = await request("/v1/admin/self-awareness/policy", { token: userToken });
  expectStatus(userAdmin, 403, "Normal user denied Admin policy read");
  results.push("403 normal user denied Admin access");

  const policyResponse = await request("/v1/admin/self-awareness/policy", { token: adminToken });
  expectStatus(policyResponse, 200, "Admin policy read");
  originalPolicy = policyResponse.data.policy;
  originalEnabled = policyResponse.data.enabled;
  expect(Array.isArray(originalPolicy?.allowedFields) && originalPolicy.allowedFields.length > 1, "Admin policy must expose its allowedFields.");
  expect(originalEnabled === true, "Self-Awareness master switch must be ON in Preview before this E2E run.");
  results.push("200 authorized Admin access");

  const adminPath = `/v1/admin/users/${userId}/self-awareness`;
  const clean = await request("/v1/self-awareness", { token: userToken, method: "DELETE" });
  expectStatus(clean, 200, "Clear dedicated Preview test-user profile before test");

  const hiddenUser = await request("/v1/self-awareness", { token: userToken });
  expectStatus(hiddenUser, 200, "Unconsented user profile read");
  expect(hiddenUser.data.profile === null && hiddenUser.data.consentRequired === true, "Unconsented user must see no profile and consentRequired=true.");

  const hiddenAdmin = await request(adminPath, { token: adminToken });
  expectStatus(hiddenAdmin, 200, "Admin view before user consent");
  expect(hiddenAdmin.data.consented === false && hiddenAdmin.data.profile === null, "Admin must not see profile before explicit consent.");
  results.push("consent-hidden profile verified for user and Admin");

  const syntheticFields = {
    likes: "E2E synthetic preference: science",
    listensTo: "E2E synthetic audio preference",
    dislikes: "E2E synthetic field scheduled for purge",
    communicationPreferences: "E2E concise explanations",
    learningPreferences: "E2E step-by-step learning",
    interests: "E2E software testing",
    selfDescription: "E2E-only test profile; not a real personal description"
  };
  const consented = await request("/v1/self-awareness", {
    token: userToken, method: "PUT", body: { consent: true, fields: syntheticFields }
  });
  expectStatus(consented, 200, "User explicitly consents and saves synthetic profile");
  expect(consented.data.saved === true, "User profile save did not confirm saved=true.");

  const userView = await request("/v1/self-awareness", { token: userToken });
  expectStatus(userView, 200, "Consented user profile read");
  const adminView = await request(adminPath, { token: adminToken });
  expectStatus(adminView, 200, "Admin view after consent");
  expect(adminView.data.consented === true && adminView.data.profile !== null, "Admin should see profile after explicit consent.");
  assert.deepEqual(userView.data.profile.fields, adminView.data.profile.fields, "User and Admin must receive exactly matching permitted profile fields.");
  for (const [key, value] of Object.entries(syntheticFields)) {
    expect(userView.data.profile.fields[key] === value, `Expected matching synthetic field ${key}`);
  }
  results.push("consented user/Admin fields match exactly");

  const reducedFields = originalPolicy.allowedFields.filter((field) => field !== "dislikes");
  expect(reducedFields.length > 0 && reducedFields.length < originalPolicy.allowedFields.length, "Policy must contain dislikes to exercise field purge.");
  const changed = await request("/v1/admin/self-awareness/policy", {
    token: adminToken, method: "PATCH",
    body: { enabled: originalEnabled, allowedFields: reducedFields }
  });
  expectStatus(changed, 200, "Temporarily remove dislikes from Preview policy");
  expect(changed.data.appliesImmediately === true, "Policy update must confirm immediate purge.");
  policyChanged = true;

  const afterPurgeUser = await request("/v1/self-awareness", { token: userToken });
  const afterPurgeAdmin = await request(adminPath, { token: adminToken });
  expectStatus(afterPurgeUser, 200, "User profile after policy purge");
  expectStatus(afterPurgeAdmin, 200, "Admin profile after policy purge");
  expect(!Object.hasOwn(afterPurgeUser.data.profile.fields, "dislikes"), "Removed field still appears in user's profile.");
  expect(!Object.hasOwn(afterPurgeAdmin.data.profile.fields, "dislikes"), "Removed field still appears in Admin's profile.");
  results.push("policy field removal purged the stored field");

  const restored = await request("/v1/admin/self-awareness/policy", {
    token: adminToken, method: "PATCH",
    body: { enabled: originalEnabled, allowedFields: originalPolicy.allowedFields }
  });
  expectStatus(restored, 200, "Restore original Preview policy");
  policyChanged = false;

  const afterRestoreUser = await request("/v1/self-awareness", { token: userToken });
  const afterRestoreAdmin = await request(adminPath, { token: adminToken });
  expectStatus(afterRestoreUser, 200, "User profile after policy restore");
  expectStatus(afterRestoreAdmin, 200, "Admin profile after policy restore");
  expect(!Object.hasOwn(afterRestoreUser.data.profile.fields, "dislikes"), "Purged field reappeared for user after policy restore.");
  expect(!Object.hasOwn(afterRestoreAdmin.data.profile.fields, "dislikes"), "Purged field reappeared for Admin after policy restore.");
  results.push("original policy restored; purged field did not reappear");

  const revoked = await request("/v1/self-awareness", { token: userToken, method: "DELETE" });
  expectStatus(revoked, 200, "User revokes consent");
  expect(revoked.data.deleted === true && revoked.data.consentRevoked === true, "Consent revoke did not confirm profile deletion.");
  const userAfterRevoke = await request("/v1/self-awareness", { token: userToken });
  const adminAfterRevoke = await request(adminPath, { token: adminToken });
  expectStatus(userAfterRevoke, 200, "User profile after revoke");
  expectStatus(adminAfterRevoke, 200, "Admin profile after revoke");
  expect(userAfterRevoke.data.profile === null && userAfterRevoke.data.consentRequired === true, "User profile remains after revoke.");
  expect(adminAfterRevoke.data.consented === false && adminAfterRevoke.data.profile === null, "Admin can still see profile after revoke.");
  results.push("consent revoke deleted profile for both user and Admin");
} finally {
  if (policyChanged && originalPolicy) {
    const restore = await request("/v1/admin/self-awareness/policy", {
      token: adminToken, method: "PATCH",
      body: { enabled: originalEnabled, allowedFields: originalPolicy.allowedFields }
    });
    expectStatus(restore, 200, "Emergency restore of original Preview policy");
  }
}

console.log(JSON.stringify({ pass: true, environment: "isolated Preview Worker", checks: results }, null, 2));
