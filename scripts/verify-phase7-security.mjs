import { readFileSync } from "node:fs";
import assert from "node:assert/strict";

const worker = readFileSync("worker.js", "utf8");
const policyUi = readFileSync("app/src/main/java/com/shahzad/intelligentai/AdvanceChatPolicyScreen.kt", "utf8");
const adminUi = readFileSync("app/src/main/java/com/shahzad/intelligentai/AdminControlCenter.kt", "utf8");

assert.match(worker, /app_builder:false/);
assert.match(worker, /web_research:true/);
assert.match(worker, /ziauddin_academic_research:false/);
assert.match(worker, /self_awareness:false/);
assert.match(worker, /toolsMasterEnabled:\(await setting\(db,"tools_master_enabled"\)\)==="true"/);

assert.match(worker, /if\(path==="\/v1\/policy" && method==="GET"\)/);
assert.match(worker, /if\(path==="\/v1\/policy\/accept" && method==="POST"\)/);
assert.match(worker, /if\(path==="\/v1\/policy\/reject" && method==="POST"\)/);
assert.match(worker, /if\(path==="\/v1\/admin\/policy" && method==="GET"\) \{\s*adminOnly\(\)/);
assert.match(worker, /if\(path==="\/v1\/admin\/policy" && method==="PATCH"\) \{\s*adminOnly\(\)/);
assert.match(worker, /if\(path==="\/v1\/admin\/policy" && method==="DELETE"\) \{\s*adminOnly\(\)/);
assert.match(worker, /if\(path==="\/v1\/admin\/policy\/publish" && method==="POST"\) \{\s*adminOnly\(\)/);
assert.match(worker, /policy_draft_updated/);
assert.match(worker, /policy_published/);
assert.match(worker, /policy_deleted/);
assert.match(worker, /policy_acceptance:%/);
assert.match(worker, /policy_rejection:%/);
assert.match(worker, /securityAuditRetained:true/);
assert.match(worker, /acceptedVersion!==version/);

assert.match(policyUi, /Reject & Sign Out/);
assert.match(policyUi, /HubApi\.rejectPublicPolicy/);
assert.match(adminUi, /Delete Published Policy/);
assert.match(adminUi, /HubApi\.deleteAdminPolicy/);
console.log("Phase 7 security, policy consent/rejection, Admin authorization, audit, and purge source checks passed.");

assert.match(worker, /chat_messages:false/);
assert.match(worker, /chat_groups:false/);
assert.match(worker, /channels:false/);
assert.match(worker, /activeTools\[String\(i\)\]=stored===null \? false/);
assert.match(worker, /Restricted security audit access requires the system Admin role/);
assert.match(worker, /security_audit_access/);
assert.match(worker, /restricted_security_audit_access/);
assert.match(worker, /user.sub,purpose,scope,resourceId,requestId/);
assert.match(worker, /Too many requests/);
assert.match(worker, /register:/);
assert.match(worker, /login:/);
assert.match(worker, /DELETE FROM membership_leave_audit WHERE expires_at<=CURRENT_TIMESTAMP/);
assert.match(worker, /DELETE FROM api_rate_limits WHERE updated_at<=datetime\('now','-1 day'\)/);
console.log("Fail-closed feature defaults, restricted security audit route, and rate-limit contracts passed.");

assert.match(worker, /\/v1\/preview\/e2e\/cleanup/);
assert.match(worker, /PREVIEW_E2E_CLEANUP_ENABLED/);
assert.match(worker, /Preview Disposable E2E/);
const previewCleanup = worker.slice(
  worker.indexOf('if(path==="/v1/preview/e2e/cleanup" && method==="POST")'),
  worker.indexOf('if(env.ADAPTIVE_QUOTA_ENABLED==="true" && user.role!=="ADMIN")')
);
assert.match(previewCleanup, /remainingTestAccounts/, "Preview cleanup must wait for the final disposable account before resetting CI limits.");
assert.match(previewCleanup, /register:"\+ip/, "Preview cleanup must reset only the CI runner registration IP counter.");
assert.match(previewCleanup, /login:"\+ip/, "Preview cleanup must reset only the CI runner login IP counter.");
assert.match(previewCleanup, /DELETE FROM api_rate_limits WHERE rate_key=/, "Preview cleanup must remove only hashed CI rate-limit keys.");
assert.match(worker, /DELETE FROM group_photos WHERE chat_id=\?/);
assert.match(worker, /DELETE FROM channels WHERE channel_id=\? AND owner_id=\?/);
assert.match(worker, /DELETE FROM membership_leave_audit WHERE user_ref=\?/);
assert.match(worker, /DELETE FROM chat_sync_jobs WHERE user_id=\?/);
