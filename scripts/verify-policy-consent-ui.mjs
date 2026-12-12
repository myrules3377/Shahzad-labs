import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const read = (path) => readFile(new URL("../" + path, import.meta.url), "utf8");
const [worker, adminUi, consentUi, mainActivity, hubApi, signupUi, secureVault, manifest, geminiClient, internetAssistant] = await Promise.all([
  read("worker.js"),
  read("app/src/main/java/com/shahzad/intelligentai/AdminControlCenter.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/AdvanceChatPolicyScreen.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/MainActivity.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/HubApi.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/AccountSecurity.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/SecureVault.kt"),
  read("app/src/main/AndroidManifest.xml"),
  read("app/src/main/java/com/shahzad/intelligentai/GeminiClient.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/InternetAssistant.kt")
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

assert.match(adminUi, /"api" to "API Settings"/, "Admin must expose API Settings.");
assert.match(adminUi, /"conversations" to "User Conversations"/, "Admin must expose User Conversations.");
assert.doesNotMatch(adminUi, /"policy" to "Add Policy"/, "Policy editor must not appear as a third Admin section.");
assert.match(adminUi, /Text\("Publish Version"\)/, "Admin must expose the requested Publish Version action.");
assert.doesNotMatch(adminUi, /Text\("Save Draft"\)/, "The retired Save Draft button must not remain in the Admin policy editor.");
assert.match(adminUi, /HubApi\.saveAdminPolicyDraft/, "Publishing must persist the latest edited policy before publication.");
assert.match(adminUi, /HubApi\.publishAdminPolicy/, "Admin editor must publish the saved policy.");
const retiredLabel = new RegExp(["Advance", "Chat"].join(" "), "i");
assert.doesNotMatch(adminUi, retiredLabel, "Retired module label must not appear in the policy section.");

assert.match(consentUi, /HubApi\.publicPolicy/, "User consent form must load the published policy.");
assert.match(worker, /publishedAt:published\.publishedAt \|\| null/, "Public policy endpoint must return the confirmed publication timestamp.");
assert.match(adminUi, /publishedAt = published\.optString\("publishedAt"\)/, "Admin must restore the server-confirmed publication timestamp.");
assert.match(adminUi, /Date: \$publishedDateLabel/, "Admin must display a real publication date or an explicit not-published state.");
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
assert.match(signupUi, /registrationPolicyVersion/, "Signup must submit the exact version the user reviewed.");
assert.match(signupUi, /HubApi\.register\(serverUrl,[\s\S]*registrationPolicyVersion/, "Signup must send policy consent with account creation.");
assert.doesNotMatch(signupUi, /HubApi\.acceptPublicPolicy/, "Signup must not perform a second policy request after creating the account.");
assert.match(hubApi, /policyVersion: Int, privateKeyBackup: JSONObject/, "Register API must carry policy version and encrypted key backup.");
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
assert.match(mainActivity, /vault\.get\("global_screen_capture_lock"\) == "true"/, "Screenshot protection must restore the last server-confirmed setting and default to OFF.");
assert.match(mainActivity, /window\.clearFlags\(WindowManager\.LayoutParams\.FLAG_SECURE\)/, "Screenshots must be allowed by default when Admin has not enabled protection.");
assert.match(secureVault, /fun SecureVault\.backendBaseUrl\(\): String = PREVIEW_BACKEND_URL/, "Preview builds must not forward session tokens to arbitrary saved backend hosts.");
assert.match(mainActivity, /prompt content omitted; chars=/, "Chat prompts must not be copied into audit summaries.");
assert.match(manifest, /android:label="Shahzad premium"/, "Android launcher must use the exact Shahzad premium brand.");
assert.doesNotMatch(mainActivity, /Shahzad Prime/, "Legacy app branding must not remain in the Android chat UI.");
assert.match(mainActivity, /Shahzad premium/, "Android chat UI must use the current app brand.");
assert.match(worker, /service:"Shahzad premium hub"/, "Worker health response must use the current app brand.");
assert.match(worker, /Return to Shahzad premium/, "Google Drive OAuth screens must use the current app brand.");
assert.match(geminiClient, /gemini-3\.1-pro-preview/, "Gemini fallback must use the published Pro preview model ID.");
assert.doesNotMatch(geminiClient, /gemini-3\.1-pro["']/, "Gemini fallback must not use the invalid non-preview Pro model ID.");
assert.match(geminiClient, /InternetAssistant\.translate\(translationIntent\.groupValues\[1\], translationIntent\.groupValues\[2\]\)/, "API-free translation intent must use the explicitly guarded offline translation path.");
assert.match(geminiClient, /No external translation API was contacted/, "API-free translation fallback must not contact an external translation API.");
assert.match(internetAssistant, /fun translate\(/, "Advanced Chat must retain its translation helper.");
assert.doesNotMatch(internetAssistant, /ToolRegistry|SmartToolRouter/, "Shared translation helper must not retain standalone Agent registry references.");
const auditRoute = routeBlock('if(path==="/v1/admin/audit" && method==="POST")', 'if(path==="/v1/app-issue" && method==="POST")');
assert.match(auditRoute, /prompt content omitted/, "Worker must discard raw prompt content from user audit submissions.");
assert.match(auditRoute, /contentStored:false/, "Worker must confirm that raw prompt content was not stored.");

const registerRoute = routeBlock('if(path==="/v1/auth/register" && method==="POST")', 'if(path==="/v1/auth/login" && method==="POST")');
assert.match(registerRoute, /b\.policyConsent!==true/, "Worker must reject signup requests without explicit policy consent.");
assert.match(registerRoute, /requestedPolicyVersion!==currentPolicyVersion/, "Worker must reject stale signup policy versions.");
assert.match(registerRoute, /policy_acceptance:/, "Signup must persist consent in the same operation as account creation.");
assert.match(registerRoute, /private_key_backup/, "Signup must save the encrypted chat-key backup atomically.");
assert.match(registerRoute, /await db\.batch\(/, "Account, key backup and policy acceptance must be committed atomically.");
const signupTokenIndex = registerRoute.indexOf("const accessToken=await issueToken");
const signupWriteIndex = registerRoute.indexOf("await db.batch");
assert.ok(signupTokenIndex >= 0 && signupTokenIndex < signupWriteIndex,
  "Signup must validate JWT signing configuration before creating an account.");
const loginRoute = routeBlock('if(path==="/v1/auth/login" && method==="POST")', 'if(path==="/v1/policy" && method==="GET")');
const loginTokenIndex = loginRoute.indexOf("const accessToken=await issueToken");
const loginSideEffectIndex = loginRoute.indexOf("UPDATE users SET last_seen");
assert.ok(loginTokenIndex >= 0 && loginTokenIndex < loginSideEffectIndex,
  "Login must validate JWT signing configuration before updating last_seen.");
const adminSetupRoute = routeBlock('if(path==="/v1/admin/setup" && method==="POST")', 'if(path==="/v1/admin/unlock" && method==="POST")');
assert.ok(
  adminSetupRoute.indexOf("const accessToken=await issueToken") >= 0 &&
  adminSetupRoute.indexOf("const accessToken=await issueToken") < adminSetupRoute.indexOf("await db.batch"),
  "One-time Admin setup must validate JWT signing before locking in credentials."
);
const adminUnlockRoute = routeBlock('if(path==="/v1/admin/unlock" && method==="POST")', 'if(path==="/v1/auth/register" && method==="POST")');
const adminUnlockTokenIndex = adminUnlockRoute.indexOf("const accessToken=await issueToken");
const adminUnlockSuccessResetIndex = adminUnlockRoute.lastIndexOf('await putSetting(db,"admin_login_failures","0")');
assert.ok(
  adminUnlockTokenIndex >= 0 && adminUnlockSuccessResetIndex >= 0 &&
  adminUnlockTokenIndex < adminUnlockSuccessResetIndex,
  "Admin unlock must validate JWT signing before clearing login lock state."
);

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
const authBlock = worker.slice(worker.indexOf("async function auth("), worker.indexOf("async function hashPassword("));
assert.match(authBlock, /policy_acceptance:/, "Worker auth must verify the current accepted policy for existing sessions.");
assert.match(authBlock, /policyExemptPaths/, "Policy status/accept/reject endpoints must remain reachable while acceptance is pending.");
assert.match(authBlock, /new Set\(\["\/v1\/policy","\/v1\/policy\/status","\/v1\/policy\/accept","\/v1\/policy\/reject"\]\)/, "Users who have not accepted yet must still be able to fetch the published policy text.");
assert.match(authBlock, /428/, "Worker must reject protected API access when policy acceptance is missing or stale.");
assert.match(mainActivity, /status\.optBoolean\("requiresAcceptance", false\)/, "Restored sessions must open the policy screen when the published version changes.");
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


assert.match(worker, /pages\.length<1 \|\| pages\.length>100/, "Admin policy drafts must accept 1–100 complete pages rather than silently enforcing an arbitrary 15-page minimum.");
assert.match(adminUi, /pages\.isEmpty\(\) -> "Add at least one policy page before saving or publishing\."/);
assert.match(adminUi, /policyValidation\.isBlank\(\)/, "Admin policy Save and Publish controls must be gated by visible validation.");
console.log("Policy consent verification PASS: Admin-only editing, complete policy rendering, explicit consent, version re-acceptance, and actionable form validation.");

assert.match(mainActivity, /BackHandler\(enabled = session != null/, "Signed-in Back presses must be handled by the app.");
assert.match(mainActivity, /"Home", "Admin" -> Toast\.makeText/, "A single Back press at root must not silently close the workspace.");
assert.match(mainActivity, /"Library" -> LibraryWorkspaceScreen/, "Library destination must open a real saved-items interface.");
assert.match(mainActivity, /DriveLibraryCard\(vault\)/, "Library interface must expose saved study files.");
assert.match(mainActivity, /onOpenArchive = \{ page = "Archive" \}/, "Library must navigate to a dedicated private chat archive screen.");
assert.match(mainActivity, /"Archive" -> Column[\s\S]*?PrivateArchiveCard\(vault, current\.userId\)/, "The dedicated archive screen must render the signed-in user's private conversations.");
assert.match(signupUi, /registrationPolicyVersion by remember \{ mutableIntStateOf\(0\) \}/, "Signup policy version must start unknown rather than a fake default.");
assert.match(signupUi, /registrationPolicyPages = emptyList\(\)/, "Signup must clear stale policy content before fetching.");
assert.match(signupUi, /LaunchedEffect\(registerMode\) \{\s*if \(registerMode\) loadRegistrationPolicy\(\)/, "Entering signup must fetch the current published policy.");
