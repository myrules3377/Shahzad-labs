import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const read = (path) => readFile(new URL("../" + path, import.meta.url), "utf8");
const [worker, adminUi, consentUi, mainActivity, hubApi, signupUi] = await Promise.all([
  read("worker.js"),
  read("app/src/main/java/com/shahzad/intelligentai/AdminControlCenter.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/AdvanceChatPolicyScreen.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/MainActivity.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/HubApi.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/AccountSecurity.kt")
]);

function routeBlock(start, end) {
  const from = worker.indexOf(start);
  assert.notEqual(from, -1, "Missing Worker route: " + start);
  const to = end ? worker.indexOf(end, from + start.length) : worker.length;
  return worker.slice(from, to < 0 ? worker.length : to);
}

for (const [start, end] of [
  ['if(path==="/v1/admin/policy" && method==="GET")', 'if(path==="/v1/admin/policy" && method==="PATCH")'],
  ['if(path==="/v1/admin/policy" && method==="PATCH")', 'if(path==="/v1/admin/policy/publish" && method==="POST")'],
  ['if(path==="/v1/admin/policy/publish" && method==="POST")', 'if(path==="/v1/ui-config" && method==="GET")']
]) {
  assert.match(routeBlock(start, end), /adminOnly\(\)/, "Admin policy mutation/read route must enforce server-side Admin authorization.");
}

assert.match(adminUi, /"policy" to "Add Policy"/, "Admin horizontal section bar must expose Add Policy.");
assert.match(adminUi, /Text\("Save Draft"\)/, "Admin must have an explicit Save Draft action.");
assert.match(adminUi, /HubApi\.publishAdminPolicy/, "Admin editor must publish the saved policy.");
const retiredLabel = new RegExp(["Advance", "Chat"].join(" "), "i");
assert.doesNotMatch(adminUi, retiredLabel, "Retired module label must not appear in the policy section.");

assert.match(consentUi, /HubApi\.publicPolicy/, "User consent form must load the published policy.");
assert.match(consentUi, /Checkbox\(/, "User consent form must require an explicit confirmation checkbox.");
assert.match(consentUi, /HubApi\.acceptPublicPolicy/, "User consent must be stored by the Worker.");
assert.match(consentUi, /Reject & Sign Out/, "Users must have an explicit reject path.");
assert.match(consentUi, /HubApi\.rejectPublicPolicy/, "Policy rejection must be stored by the Worker.");
assert.match(adminUi, /Delete Published Policy/, "Authorized Admin must have a policy deletion control.");
assert.match(adminUi, /HubApi\.deleteAdminPolicy/, "Admin policy deletion must call the Worker.");

assert.match(consentUi, /pages\.forEachIndexed/, "The complete published policy pages must be rendered.");
assert.doesNotMatch(consentUi, retiredLabel, "Retired module label must not appear in the policy form.");

assert.match(mainActivity, /HubApi\.policyStatus/, "Restored sessions must be validated against the server.");
assert.match(mainActivity, /statusCode == 401/, "Only an expired/invalid session must be cleared; transient network failures must not log users out.");
assert.match(mainActivity, /page = "Hub"/, "Returning users must enter Hub without a second policy prompt.");
assert.doesNotMatch(mainActivity, /requiresAcceptance\(true\).*HubPolicy/s, "Returning users must not be gated by a second policy consent screen.");
assert.match(signupUi, /HubApi\.publicPolicy/, "New-user signup must load the latest Admin-published policy.");
assert.match(signupUi, /HubApi\.acceptPublicPolicy/, "New-user signup must record policy acceptance once.");
assert.match(signupUi, /registrationPolicyPages = fetched/, "Signup must display the actual published policy, not a hardcoded sample.");
assert.match(signupUi, /published policy available nahi karwai/, "Signup must block if Admin has not published a policy.");
assert.doesNotMatch(mainActivity, /hasCurrentAdvanceChatConsent|ADVANCE_CHAT_POLICY_CONSENT_VERSION/, "Old local-only consent bypass must be removed.");

assert.match(hubApi, /suspend fun policyStatus/, "HubApi must expose policy status.");
assert.match(hubApi, /suspend fun acceptPublicPolicy/, "HubApi must expose policy acceptance.");
assert.ok(hubApi.includes('put("consent", true)'), "HubApi must send explicit consent after checkbox confirmation.");
assert.match(worker, /web_research:true/, "General public web research must be enabled by default.");
assert.match(adminUi, /screenshotProtectionEnabled by remember \{ mutableStateOf\(false\) \}/, "Admin screenshot protection must default OFF so screenshots are allowed.");
assert.match(mainActivity, /screenshotProtectionEnabled", false/, "Client screenshot protection must default OFF until Admin enables it.");
assert.match(mainActivity, /Screenshot protection \(Admin managed\)/, "Screenshot permission must be controlled globally by Admin, not overridden by individual users.");

const publicPolicyRoute = routeBlock('if(path==="/v1/policy" && method==="GET")', 'if(path==="/v1/policy/status"');
assert.match(publicPolicyRoute, /published\.pages/, "Public policy endpoint must return published page text.");
const statusRoute = routeBlock('if(path==="/v1/policy/status" && method==="GET")', 'if(path==="/v1/admin/ai/providers" && method==="GET")');
assert.ok(
  worker.slice(0, worker.indexOf('if(path==="/v1/policy/status" && method==="GET")'))
    .includes("const user=await auth(req,env,false);"),
  "Policy status must be placed after session authentication."
);
assert.match(statusRoute, /user\.sub/, "Policy status must be scoped to the authenticated user.");
assert.match(statusRoute, /acceptedVersion!==version/, "A changed policy version must require renewed acceptance.");
const acceptRoute = routeBlock('if(path==="/v1/policy/accept" && method==="POST")', 'if(path==="/v1/admin/policy"');
assert.match(acceptRoute, /version!==currentVersion/, "Acceptance must reject stale policy versions.");
assert.ok(acceptRoute.includes("b.consent!==true"), "Worker must require explicit policy confirmation.");
assert.match(acceptRoute, /pages\.length===0/, "Acceptance must be blocked until a policy is published.");
const rejectRoute = routeBlock('if(path==="/v1/policy/reject" && method==="POST")', 'if(path==="/v1/admin/policy"');
assert.match(rejectRoute, /policy_rejection:/, "User rejection must be persisted.");
const deleteRoute = routeBlock('if(path==="/v1/admin/policy" && method==="DELETE")', 'if(path==="/v1/admin/policy/publish"');
assert.match(deleteRoute, /adminOnly\(\)/, "Policy deletion must be Admin-only.");
assert.match(deleteRoute, /policy_acceptance:%/);
assert.match(deleteRoute, /policy_rejection:%/);
assert.match(deleteRoute, /policy_deleted/);


console.log("Policy consent verification PASS: Admin-only editing, published policy rendering, explicit user consent, version re-acceptance, and legacy label exclusion.");
