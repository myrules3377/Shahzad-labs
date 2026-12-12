import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
const read = (path) => readFile(new URL("../" + path, import.meta.url), "utf8");
const [worker, api, crypto, hub, main, migration] = await Promise.all([
  read("worker.js"),
  read("app/src/main/java/com/shahzad/intelligentai/HubApi.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/MessageCrypto.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/EncryptedHubScreen.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/MainActivity.kt"),
  read("migrations/0024_channel_media_attachments.sql")
]);

// AI Agent image attachments: dedicated screenshot picker and online-only AI processing.
assert.match(main, /Text\("Photos \/ Images"\)/);
assert.match(main, /Add files, photos, camera or research options/);
assert.match(main, /showAgentAttachmentMenu/);
assert.match(main, /contentPicker\.launch\(arrayOf\("image\/\*"\)\)/);
assert.match(main, /prompt\.isBlank\(\) && contentBytes == null && contentText\.isBlank\(\)/);
assert.match(main, /Please analyze the attached image/);
assert.match(main, /Selected screenshot preview/);
assert.match(main, /contentUri = uri/);
assert.match(main, /A completed answer consumes the selected attachment/);
assert.match(main, /contentBytes = null/);
assert.ok(!main.includes('chatMode == "ALGORITHM"'));
assert.ok(!main.includes("ChatEngineModeSelector"));
const attachmentProviderPolicy = await read("app/src/main/java/com/shahzad/intelligentai/AttachmentProviderKeyPolicy.kt");
assert.match(main, /AttachmentProviderKeyPolicy\.keyNameFor\(/);
assert.match(main, /hasImageAttachment = contentBytes != null && contentMime\.startsWith\("image\/"\)/);
assert.match(main, /AttachmentProviderKeyPolicy\.modelNameFor\(/);
assert.match(attachmentProviderPolicy, /hasImageAttachment && hasImageKey -> "image_key"/);
assert.match(attachmentProviderPolicy, /selectedKeyName == "image_key"/);
assert.match(attachmentProviderPolicy, /imageModel/);
assert.match(main, /AI response failed:/);
assert.match(main, /\[redacted\]/);

// Video source checker: autoplay is muted, compact after two minutes, and opens with sound.
assert.match(main, /player\.volume = 0f/);
assert.match(main, /delay\(120_000\)/);
assert.match(main, /fun openWithSound\(\)/);
assert.match(main, /player\.volume = volume\.coerceIn\(0f, 1f\)/);
assert.match(main, /VideoPreview\(input\.trim\(\), LocalContext\.current\)/);
assert.match(main, /filterNot \{ it\.trim\(\)\.startsWith\("Source:"/);

// Chat attachments: encrypted media is downloaded and decrypted into a local preview.
assert.match(hub, /val localFirstMessages = \(cachedMessages \+ locallyQueuedMessages\)/);
assert.match(hub, /val successfulPages = pageResults\.mapNotNull/);
assert.match(hub, /Local messages remain available/);
assert.match(hub, /messages = localFirstMessages/);
assert.doesNotMatch(hub, /Text\("My ID: \\$userId"/);
assert.match(main, /combinedClickable\([\s\S]*onLongClick = \{ activeMessageMenuId = message\.id \}/);
assert.match(main, /Text\("Files \/ Context"\)/);
assert.match(main, /heightIn\(max = 184\.dp\)/);
assert.match(main, /minLines = 1,[\s\S]*maxLines = 4/);
assert.match(hub, /HubApi\.downloadFile\(baseUrl, token, row\.fileId!!\)/);
assert.match(hub, /MessageCrypto\.decryptBytes\(vault, userId, envelope\)/);
assert.match(hub, /attachmentPreviews = attachmentPreviews \+ \(row\.id to preview\.absolutePath\)/);

// WhatsApp-style status video: muted autoplay, two-minute compact mode and sound-on expansion.
assert.match(hub, /volume = 0f/);
assert.match(hub, /delay\(120_000\)/);
assert.match(hub, /Full video \+ sound/);
assert.match(hub, /delayAutoplayForStatus = true/);
assert.match(hub, /delay\(3_000\)/);
assert.match(hub, /playWhenReady = !delayAutoplayForStatus/);


// Channel media: fingerprint-wrapped encryption, member-only download and owner/admin upload.
assert.match(crypto, /fun encryptBytesForPublicKeys/);
assert.match(api, /suspend fun uploadChannelMedia/);
assert.match(api, /suspend fun downloadChannelMedia/);
assert.match(worker, /channelMediaUploadMatch/);
assert.match(worker, /Only channel owners and admins can publish media/);
assert.match(worker, /channelMediaDownloadMatch/);
assert.match(worker, /Channel membership required/);
assert.match(worker, /Encrypted channel media envelope is incomplete/);
assert.match(worker, /drive_file_id AS driveFileId/);
assert.match(hub, /MessageCrypto\.encryptBytesForPublicKeys\(original, publicKeys\)/);
assert.match(hub, /HubApi\.uploadChannelMedia/);
assert.match(hub, /HubApi\.downloadChannelMedia/);
assert.match(hub, /channelMediaPreviews = channelMediaPreviews \+ \(post\.id to file\.absolutePath\)/);
assert.match(migration, /ALTER TABLE channel_posts ADD COLUMN drive_file_id TEXT/);
assert.match(migration, /ALTER TABLE channel_posts ADD COLUMN mime_type TEXT/);
assert.match(migration, /ALTER TABLE channel_posts ADD COLUMN original_name TEXT/);

console.log("Video preview, encrypted chat media, and encrypted channel media source contracts passed.");
