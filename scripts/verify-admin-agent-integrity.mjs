import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const read = (path) => readFile(new URL("../" + path, import.meta.url), "utf8");
const [admin, main, navigation, hub, features, api, worker, auth, userAuth, providerUi] = await Promise.all([
  read("app/src/main/java/com/shahzad/intelligentai/AdminControlCenter.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/MainActivity.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/PremiumNavigation.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/EncryptedHubScreen.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/AdvanceChatFeatures.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/HubApi.kt"),
  read("worker.js"),
  read("app/src/main/java/com/shahzad/intelligentai/auth/core/AuthRepository.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/auth/user/UserSignUpContent.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/AdminAiProviderRegistryCard.kt")
]);

// The retired standalone AI Agent must not be reachable from the app.
assert.doesNotMatch(main, /private fun ChatScreen\(/);
assert.doesNotMatch(main, /AdminPersonalAiScreen|IdeasScreen|SelfAwarenessCenter|ToolRegistry|SmartToolRouter/);
assert.doesNotMatch(navigation, /AI Agent/);
assert.match(navigation, /"Hub", "✉", "Advanced Chat"/);

// Every successful login and restored session opens Advanced Chat after a 2-second welcome.
assert.match(main, /Text\("Welcome to your Premium"\)/);
assert.match(main, /delay\(2_000L\)/);
assert.match(main, /page = "Hub"/);
assert.match(main, /AuthGatewayScreen\(vault\)/);

// Advanced Chat and its existing AI actions must remain intact.
assert.match(hub, /AdvanceChatFeaturesPanel\(/);
assert.match(hub, /AI Tone Fixer/);
assert.match(hub, /HubApi\.downloadFile/);
assert.match(features, /"summary"/);
assert.match(features, /"translate"/);
assert.match(features, /"quick"/);
assert.match(features, /"polish"/);
assert.match(features, /HubApi\.aiChat/);
assert.match(features, /HubApi\.aiAttachment/);
assert.match(hub, /HubApi\.aiChat\(/);
assert.match(hub, /InternetAssistant\.translate/);

// Admin exposes only the two requested sections.
assert.match(admin, /"api" to "API Settings"/);
assert.match(admin, /"conversations" to "User Conversations"/);
assert.match(admin, /if \(activeAdminSection == "api"\)/);
assert.match(admin, /if \(activeAdminSection == "conversations"\)/);
assert.doesNotMatch(admin, /All Agent AI Tools|ADMIN LIVE UI & THEME CONTROL|VIP WARNING & BAN CONTROL|BACKUP & DATA EXPORT/);

// API configuration and Cloudflare Worker connection remain available.
assert.match(admin, /AdminAiProviderRegistryCard\(baseUrl, adminAccessToken\)/);
assert.match(providerUi, /HubApi\.adminAiProviderRegistry/);
assert.match(providerUi, /HubApi\.testAdminAiProvider/);
assert.match(api, /suspend fun health\(/);
assert.match(worker, /Cloudflare/);
assert.match(main, /AdminBackendSettingsCard/);

// Admin user conversation review remains encrypted and user-scoped.
assert.match(admin, /HubApi\.adminUsers/);
assert.match(admin, /HubApi\.adminChats/);
assert.match(admin, /fetchAdminReviewMessages\(baseUrl, adminAccessToken, vault, id\)/);
assert.match(admin, /HubApi\.adminSendChatMessage/);
assert.match(admin, /HubApi\.setAdminUserMessagesEnabled/);
assert.match(api, /suspend fun adminSendChatMessage/);
assert.match(worker, /adminOnly\(\)/);

// Login, signup and authentication are retained.
assert.match(auth, /class AuthRepository/);
assert.match(userAuth, /UserSignUpContent/);
assert.match(main, /LocalAuthStore\.restore\(vault\)/);

console.log("Standalone Agent removal, Advanced Chat preservation, API/Cloudflare, Admin conversations, and authentication checks passed.");
