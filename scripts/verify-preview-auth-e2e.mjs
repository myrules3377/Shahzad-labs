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

const publishedPolicy = await request("/v1/policy");
assert.equal(publishedPolicy.status, 200, "Public signup policy must be readable");
const publishedPolicyVersion = Number(publishedPolicy.data.version || 0);
const hasPublishedPolicy = publishedPolicyVersion > 0 &&
  Array.isArray(publishedPolicy.data.pages) && publishedPolicy.data.pages.length > 0;

// Signup must remain blocked until an Admin publishes a real policy. Do not
// seed or mutate shared Preview policy data just to make this test pass.
if (!hasPublishedPolicy) {
  console.log(JSON.stringify({
    pass: true,
    target: "isolated Preview Worker only",
    policyPublication: "NOT_CONFIGURED",
    signupGate: "BLOCKED_UNTIL_ADMIN_PUBLISHES_POLICY",
    authenticatedSignupAndGovernanceE2E: "SKIPPED_NO_PUBLISHED_POLICY",
    previewDataMutated: false
  }));
  process.exit(0);
}

const accounts = [];
const usedIds = new Set();
let loginRateLimit = "NOT_RUN";
let governanceRuntime = "SKIPPED_DEFAULT_OFF";
let featureProbe = { channels: "NOT_RUN", groups: "NOT_RUN" };
let cleanupStatus = "NOT_RUN";
const cleanupResults = [];
let ownerCleanupResult = null;
let governanceAssertionsPassed = false;
const png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jJr8AAAAASUVORK5CYII=";

function newDisposableUser() {
  let userId;
  do { userId = String(randomInt(1000000, 9999999)); } while (usedIds.has(userId));
  usedIds.add(userId);
  return {
    userId,
    displayName: "Preview Disposable E2E",
    gender: "Prefer not to say",
    password: "Preview-E2E-Disposable-2026!",
    publicKey: "PREVIEW_E2E_PUBLIC_KEY_" + userId + "_" + "x".repeat(180)
  };
}

function registrationPayload(user, consent = true, version = publishedPolicyVersion) {
  return {
    ...user,
    policyVersion: version,
    policyConsent: consent,
    privateKeyBackup: {
      version: 1,
      kdf: "PBKDF2WithHmacSHA256",
      iterations: 310000,
      publicKey: user.publicKey,
      salt: "s".repeat(24),
      iv: "i".repeat(16),
      ciphertext: "c".repeat(96)
    }
  };
}

async function createDisposableAccount() {
  const user = newDisposableUser();
  const registration = await request("/v1/auth/register", "POST", registrationPayload(user));
  assert.equal(registration.status, 201, "Each E2E account must be freshly registered with current policy consent");
  assert.ok(registration.data.accessToken, "Registration must issue a cleanup-capable access token");
  const account = { ...user, token: registration.data.accessToken };
  accounts.push(account);
  return account;
}

async function expectStatus(path, method, body, token, status, label) {
  const result = await request(path, method, body, token);
  assert.equal(result.status, status, label + " (expected HTTP " + status + ", got " + result.status + ")");
  return result;
}

let signupConsentRuntime = "SKIPPED_GOVERNANCE_REGISTRATION_BUDGET";

try {
  const owner = await createDisposableAccount();

  const login = await request("/v1/auth/login", "POST", {
    userId: owner.userId,
    password: owner.password
  });
  assert.equal(login.status, 200, "Disposable Preview account login must succeed");
  assert.ok(login.data.accessToken, "Login must issue an access token");
  assert.equal(login.data.user.userId, owner.userId);

  await expectStatus("/v1/policy/status", "GET", undefined, undefined, 401, "Missing bearer token must be rejected");
  await expectStatus("/v1/policy/status", "GET", undefined, "not.a.valid.token", 401, "Malformed bearer token must be rejected");
  const authenticated = await request("/v1/policy/status", "GET", undefined, owner.token);
  assert.equal(authenticated.status, 200, "Valid authenticated Preview request must pass");
  assert.ok(typeof authenticated.data.version === "number");
  assert.equal(authenticated.data.acceptedVersion, publishedPolicyVersion, "Signup must atomically persist acceptance of the exact published policy version");
  assert.equal(authenticated.data.requiresAcceptance, false, "Newly registered user must not receive a second policy prompt");
  await expectStatus("/v1/admin/config", "GET", undefined, owner.token, 403, "Normal user must not access Admin configuration");
  await expectStatus("/v1/security/audit/membership-leaves", "POST", {
    scope: "GROUP", resourceId: "synthetic-group-123", purpose: "abuse_investigation", requestId: "preview-audit-test-0001"
  }, owner.token, 403, "Normal user must not access restricted membership audit");

  // Per-account login limiter: the successful login above is request 1.
  // Seven wrong passwords (requests 2–8) remain 401; request 9 must be throttled.
  for (let attempt = 1; attempt <= 7; attempt++) {
    await expectStatus("/v1/auth/login", "POST", {
      userId: owner.userId,
      password: "Definitely-Wrong-Preview-Password!"
    }, undefined, 401, "Wrong password attempt " + attempt + " must remain 401");
  }
  await expectStatus("/v1/auth/login", "POST", {
    userId: owner.userId,
    password: "Definitely-Wrong-Preview-Password!"
  }, undefined, 429, "Ninth account login attempt must be rate-limited");
  loginRateLimit = "PASS_429_AFTER_8_TOTAL_ATTEMPTS";

  // Safe feature probes: invalid payloads cannot create resources.
  const channelsProbe = await request("/v1/channels", "POST", { name: "", description: "" }, owner.token);
  const groupsProbe = await request("/v1/chats", "POST", {
    memberIds: ["1234567", "1234568"], name: "Preview feature probe"
  }, owner.token);
  featureProbe = { channels: channelsProbe.status, groups: groupsProbe.status };

  if (channelsProbe.status === 403 && groupsProbe.status === 403) {
    governanceRuntime = "SKIPPED_FEATURES_CONFIRMED_OFF";
    // With governance OFF there is room under the five-signups-per-IP guard
    // to exercise both negative consent cases in the live Preview Worker.
    const noConsentUser = newDisposableUser();
    await expectStatus("/v1/auth/register", "POST", registrationPayload(noConsentUser, false), undefined, 400,
      "Server must reject account creation without explicit policy consent");
    const stalePolicyUser = newDisposableUser();
    await expectStatus("/v1/auth/register", "POST", registrationPayload(stalePolicyUser, true, publishedPolicyVersion - 1), undefined, 409,
      "Server must reject signup against a stale policy version");
    signupConsentRuntime = "PASS_NO_CONSENT_AND_STALE_POLICY_REJECTED";
  } else {
    assert.equal(channelsProbe.status, 400, "Channels must be enabled together for governance E2E or remain OFF");
    assert.equal(groupsProbe.status, 404, "Chat messages and groups must both be enabled for governance E2E or remain OFF");
    governanceRuntime = "RUNNING";

    const leader1 = await createDisposableAccount();
    const leader2 = await createDisposableAccount();
    const miniLeader = await createDisposableAccount();
    const member = await createDisposableAccount();

    // Channel A verifies the exact four-Leader roster and rejects an invalid three-Leader roster.
    const channelAResult = await request("/v1/channels", "POST", {
      name: "Preview E2E Four Leaders", description: "Disposable governance verification"
    }, owner.token);
    assert.equal(channelAResult.status, 201);
    const channelA = channelAResult.data.channel.channelId;
    for (const account of [leader1, leader2, miniLeader, member]) {
      await expectStatus("/v1/channels/" + encodeURIComponent(channelA) + "/subscribe", "POST", {}, account.token, 200, "Channel A subscription");
    }
    const fourLeaders = await request("/v1/channels/" + encodeURIComponent(channelA) + "/leaders", "PATCH", {
      leaderIds: [leader1.userId, leader2.userId, miniLeader.userId, member.userId]
    }, owner.token);
    assert.equal(fourLeaders.status, 200);
    assert.equal(fourLeaders.data.leaderCount, 4);
    await expectStatus("/v1/channels/" + encodeURIComponent(channelA) + "/leaders", "PATCH", {
      leaderIds: [leader1.userId, leader2.userId, miniLeader.userId]
    }, owner.token, 400, "Three-Leader roster must be rejected");

    // Channel B verifies Owner, Leader, Mini Leader and ordinary Member permissions.
    const channelBResult = await request("/v1/channels", "POST", {
      name: "Preview E2E Hierarchy", description: "Disposable role-matrix verification"
    }, owner.token);
    assert.equal(channelBResult.status, 201);
    const channelB = channelBResult.data.channel.channelId;
    for (const account of [leader1, leader2, miniLeader, member]) {
      await expectStatus("/v1/channels/" + encodeURIComponent(channelB) + "/subscribe", "POST", {}, account.token, 200, "Channel B subscription");
    }
    const twoLeaders = await request("/v1/channels/" + encodeURIComponent(channelB) + "/leaders", "PATCH", {
      leaderIds: [leader1.userId, leader2.userId]
    }, owner.token);
    assert.equal(twoLeaders.status, 200);
    assert.equal(twoLeaders.data.leaderCount, 2);

    const miniAssignment = await request("/v1/channels/" + encodeURIComponent(channelB) + "/mini-leaders", "PATCH", {
      userIds: [miniLeader.userId]
    }, leader1.token);
    assert.equal(miniAssignment.status, 200);
    await expectStatus("/v1/channels/" + encodeURIComponent(channelB) + "/mini-leaders", "PATCH", {
      userIds: [miniLeader.userId]
    }, leader2.token, 403, "A Leader cannot take over another Leader's Mini Leader");
    await expectStatus("/v1/channels/" + encodeURIComponent(channelB) + "/mini-leaders", "PATCH", {
      userIds: [member.userId]
    }, miniLeader.token, 403, "Mini Leader cannot manage Mini Leaders");
    await expectStatus("/v1/channels/" + encodeURIComponent(channelB) + "/leaders", "PATCH", {
      leaderIds: [leader1.userId, leader2.userId]
    }, member.token, 403, "Ordinary Member cannot appoint Leaders");

    const ownerMembers = await request("/v1/channels/" + encodeURIComponent(channelB) + "/members", "GET", undefined, owner.token);
    assert.equal(ownerMembers.status, 200);
    assert.equal(ownerMembers.data.memberIdsHidden, true);
    assert.equal(ownerMembers.data.members.length, 0);
    assert.equal(ownerMembers.data.visibility, "HIDDEN");
    const visibility = await request("/v1/channels/" + encodeURIComponent(channelB) + "/member-visibility", "PATCH", {
      visibility: "SHOW"
    }, owner.token);
    assert.equal(visibility.status, 200);
    const ownerAfterShow = await request("/v1/channels/" + encodeURIComponent(channelB) + "/members", "GET", undefined, owner.token);
    assert.equal(ownerAfterShow.data.memberIdsHidden, true);
    assert.equal(ownerAfterShow.data.members.length, 0);
    const memberAfterShow = await request("/v1/channels/" + encodeURIComponent(channelB) + "/members", "GET", undefined, member.token);
    assert.equal(memberAfterShow.status, 200);
    assert.equal(memberAfterShow.data.memberIdsHidden, false);
    assert.ok(memberAfterShow.data.members.some(x => x.userId === member.userId));
    await expectStatus("/v1/channels/" + encodeURIComponent(channelB) + "/member-visibility", "PATCH", {
      visibility: "HIDDEN"
    }, member.token, 403, "Ordinary Member cannot change channel visibility");
    await expectStatus("/v1/channels/" + encodeURIComponent(channelB) + "/member-visibility", "PATCH", {
      visibility: "HIDDEN"
    }, leader1.token, 403, "Leader cannot change Owner-only channel visibility");
    await expectStatus("/v1/channels/" + encodeURIComponent(channelA) + "/leave", "POST", {}, owner.token, 409, "Channel Owner cannot leave without transfer");
    await expectStatus("/v1/channels/" + encodeURIComponent(channelB) + "/leave", "POST", {}, leader1.token, 409, "Leader cannot leave while roster invariant would break");
    await expectStatus("/v1/channels/" + encodeURIComponent(channelB) + "/leave", "POST", {}, miniLeader.token, 200, "Mini Leader can leave and create a minimized audit record");

    // Group Admin, ordinary member, invite, photo and membership lifecycle tests.
    const groupResult = await request("/v1/chats", "POST", {
      memberIds: [leader1.userId, leader2.userId, miniLeader.userId, member.userId],
      name: "Preview E2E Governance Group",
      icon: "👥"
    }, owner.token);
    assert.equal(groupResult.status, 201);
    const groupId = groupResult.data.chatId;

    const initialAdmins = await request("/v1/groups/" + encodeURIComponent(groupId) + "/admins", "GET", undefined, owner.token);
    assert.equal(initialAdmins.status, 200);
    assert.ok(initialAdmins.data.admins.some(x => x.userId === owner.userId), "Group creator must be first Group Admin");

    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/details", "PATCH", {
      name: "Unauthorized edit", icon: "👥", description: "not allowed"
    }, leader2.token, 403, "Ordinary group member cannot edit details");
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/invite-link", "POST", {}, leader2.token, 403, "Ordinary group member cannot create invite");
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/photo", "PUT", {
      mimeType: "image/png", imageData: png
    }, leader2.token, 403, "Ordinary group member cannot change group photo");
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/admins", "POST", {
      userId: miniLeader.userId
    }, leader2.token, 403, "Ordinary group member cannot appoint Group Admin");

    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/admins", "POST", {
      userId: leader1.userId
    }, owner.token, 200, "Owner appoints a Group Admin");
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/details", "PATCH", {
      name: "Preview E2E Updated Group", icon: "👥", description: "Admin update verified"
    }, leader1.token, 200, "Group Admin can edit group details");

    const invite = await request("/v1/groups/" + encodeURIComponent(groupId) + "/invite-link", "POST", {}, leader1.token);
    assert.equal(invite.status, 200);
    assert.equal(invite.data.created, true);
    assert.ok(invite.data.token);

    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/photo", "PUT", {
      mimeType: "image/png", imageData: png
    }, leader1.token, 200, "Group Admin can upload validated PNG photo");
    const photoRead = await request("/v1/groups/" + encodeURIComponent(groupId) + "/photo", "GET", undefined, leader2.token);
    assert.equal(photoRead.status, 200);
    assert.equal(photoRead.data.photo.mimeType, "image/png");
    assert.equal(photoRead.data.photo.imageData, png);

    const removedMember = await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/members", "DELETE", {
      userId: member.userId
    }, leader1.token, 200, "Group Admin can remove a member");
    assert.equal(removedMember.data.alreadyRemoved, false);
    const repeatedRemoval = await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/members", "DELETE", {
      userId: member.userId
    }, leader1.token, 200, "Repeated member removal must be idempotent for safe offline retry");
    assert.equal(repeatedRemoval.data.alreadyRemoved, true);
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/photo", "GET", undefined, member.token, 403, "Removed member loses group access");
    const acceptedInvite = await request("/v1/group-invites/accept", "POST", { token: invite.data.token }, member.token);
    assert.equal(acceptedInvite.status, 200);
    assert.equal(acceptedInvite.data.joined, true);
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/photo", "GET", undefined, member.token, 200, "Rejoined member regains group photo access");
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/invite-link", "DELETE", {}, leader1.token, 200, "Group Admin can revoke invite");
    await expectStatus("/v1/group-invites/accept", "POST", { token: invite.data.token }, member.token, 410, "Revoked invite token must be rejected");

    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/members", "DELETE", {
      userId: miniLeader.userId
    }, leader1.token, 200, "Group Admin can remove another member");
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/members", "POST", {
      userIds: [miniLeader.userId]
    }, leader1.token, 200, "Group Admin can add an existing user back");

    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/admins", "DELETE", {
      userId: owner.userId
    }, leader1.token, 200, "Group Admin can remove a redundant Admin");
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/admins", "DELETE", {
      userId: leader1.userId
    }, leader1.token, 409, "Group must retain at least one Admin");
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/leave", "POST", {}, leader1.token, 409, "Last Group Admin cannot leave");
    await expectStatus("/v1/groups/" + encodeURIComponent(groupId) + "/leave", "POST", {}, member.token, 200, "Ordinary member can leave group and create audit record");
    governanceAssertionsPassed = true;
  }
} finally {
  const cleanupFailures = [];
  // Attempt every disposable-account cleanup even if one request fails.
  // A transient error must not prevent later synthetic accounts from being removed.
  for (const account of accounts) {
    try {
      const cleanup = await request("/v1/preview/e2e/cleanup", "POST", { userId: account.userId }, account.token);
      if (cleanup.status !== 200 || cleanup.data.cleaned !== true) {
        cleanupFailures.push({
          userId: account.userId,
          status: cleanup.status,
          cleaned: cleanup.data.cleaned === true
        });
      } else {
        cleanupResults.push({ userId: account.userId, ...cleanup.data });
        if (account.userId === accounts[0]?.userId) ownerCleanupResult = cleanup.data;
      }
    } catch (error) {
      cleanupFailures.push({ userId: account.userId, error: String(error) });
    }
  }
  if (governanceAssertionsPassed) {
    if (ownerCleanupResult?.groupsRemoved !== 1) {
      cleanupFailures.push({ check: "disposable group cleanup", actual: ownerCleanupResult?.groupsRemoved ?? "OWNER_CLEANUP_MISSING" });
    }
    if (ownerCleanupResult?.channelsRemoved !== 2) {
      cleanupFailures.push({ check: "disposable channel cleanup", actual: ownerCleanupResult?.channelsRemoved ?? "OWNER_CLEANUP_MISSING" });
    }
  }
  cleanupStatus = cleanupFailures.length === 0 ? "PASS" : "FAIL";
  if (cleanupFailures.length > 0) {
    throw new Error("Preview E2E cleanup failed after attempting every synthetic account: " + JSON.stringify(cleanupFailures));
  }
}

console.log(JSON.stringify({
  pass: true,
  target: "isolated Preview Worker only",
  syntheticAccountsCreated: accounts.length,
  cleanup: cleanupStatus,
  missingTokenRejected: "PASS",
  malformedTokenRejected: "PASS",
  authenticatedRequest: "PASS",
  normalUserAdminAccess: "403_FORBIDDEN",
  restrictedAuditAccess: "403_FORBIDDEN",
  loginRateLimit,
  signupConsentRuntime,
  groupMemberRemovalRetry: governanceRuntime === "RUNNING" ? "PASS_IDEMPOTENT_ALREADY_REMOVED" : "NOT_RUN_FEATURES_OFF",
  governanceRuntime,
  featureProbe,
  resourcesRemoved: ownerCleanupResult ? { groups: ownerCleanupResult.groupsRemoved, channels: ownerCleanupResult.channelsRemoved } : null,
  governanceCoverage: governanceRuntime === "RUNNING" ? [
    "two-or-four Leader roster",
    "Owner/Leader/Mini Leader/Member permissions",
    "channel member-ID privacy",
    "channel leave restrictions and Mini Leader leave",
    "Group creator first Admin",
    "Group Admin/member authorization",
    "group details and invite lifecycle",
    "group photo upload and retrieval",
    "member removal/rejoin/leave",
    "last Group Admin protection"
  ] : []
}, null, 2));
