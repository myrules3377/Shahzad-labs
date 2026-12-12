import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
const read = (path) => readFile(new URL("../" + path, import.meta.url), "utf8");
const [worker, api, crypto, hub, main, migration, advancedFeatures] = await Promise.all([
  read("worker.js"),
  read("app/src/main/java/com/shahzad/intelligentai/HubApi.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/MessageCrypto.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/EncryptedHubScreen.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/MainActivity.kt"),
  read("migrations/0024_channel_media_attachments.sql"),
  read("app/src/main/java/com/shahzad/intelligentai/AdvanceChatFeatures.kt")
]);

// The standalone AI Agent has been retired. Sign-in now opens Advanced Chat
// after the short premium welcome screen, and Advanced Chat owns its AI actions.
assert.doesNotMatch(main, /private fun ChatScreen\(/);
assert.doesNotMatch(main, /AI Agent/);
assert.match(main, /Text\("Welcome to your Premium"\)/);
assert.match(main, /delay\(2_000L\)/);
assert.match(main, /page = "Hub"/);
assert.match(hub, /AdvanceChatFeaturesPanel\(/);
assert.match(advancedFeatures, /"summary"/);
assert.match(advancedFeatures, /"translate"/);
assert.match(advancedFeatures, /"quick"/);
assert.match(advancedFeatures, /"polish"/);
assert.match(advancedFeatures, /GeminiClient\.ask/);

// Advanced Chat media: encrypted media is downloaded and decrypted locally.
assert.match(hub, /val localFirstMessages = \(cachedMessages \+ locallyQueuedMessages\)/);
assert.match(hub, /val successfulPages = pageResults\.mapNotNull/);
assert.match(hub, /Local messages remain available/);
assert.match(hub, /messages = localFirstMessages/);
assert.doesNotMatch(hub, /Text\("My ID: \\$userId"/);
assert.match(hub, /HubApi\.downloadFile\(baseUrl, token, row\.fileId!!\)/);
assert.match(hub, /MessageCrypto\.decryptBytes\(vault, userId, envelope\)/);
assert.match(hub, /attachmentPreviews = attachmentPreviews \+ \(row\.id to preview\.absolutePath\)/);
assert.match(hub, /MessageCrypto\.encryptBytesForPublicKeys\(original, publicKeys\)/);

// Status videos remain muted on autoplay, then compact after two minutes.
assert.match(hub, /volume = 0f/);
assert.match(hub, /delay\(120_000\)/);
assert.match(hub, /Full video \+ sound/);
assert.match(hub, /delayAutoplayForStatus = true/);
assert.match(hub, /delay\(3_000\)/);

// Channel media remains encrypted and restricted to channel members/admins.
assert.match(crypto, /fun encryptBytesForPublicKeys/);
assert.match(api, /suspend fun uploadChannelMedia/);
assert.match(api, /suspend fun downloadChannelMedia/);
assert.match(worker, /channelMediaUploadMatch/);
assert.match(worker, /Only channel owners and admins can publish media/);
assert.match(worker, /channelMediaDownloadMatch/);
assert.match(worker, /Channel membership required/);
assert.match(worker, /Encrypted channel media envelope is incomplete/);
assert.match(worker, /drive_file_id AS driveFileId/);
assert.match(hub, /HubApi\.uploadChannelMedia/);
assert.match(hub, /HubApi\.downloadChannelMedia/);
assert.match(hub, /channelMediaPreviews = channelMediaPreviews \+ \(post\.id to file\.absolutePath\)/);
assert.match(migration, /ALTER TABLE channel_posts ADD COLUMN drive_file_id TEXT/);
assert.match(migration, /ALTER TABLE channel_posts ADD COLUMN mime_type TEXT/);
assert.match(migration, /ALTER TABLE channel_posts ADD COLUMN original_name TEXT/);

console.log("Advanced Chat AI actions, encrypted chat media, and encrypted channel media contracts passed.");
