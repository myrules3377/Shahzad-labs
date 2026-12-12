import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const read = (path) => readFile(new URL("../" + path, import.meta.url), "utf8");
const [main, hub, features] = await Promise.all([
  read("app/src/main/java/com/shahzad/intelligentai/MainActivity.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/EncryptedHubScreen.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/AdvanceChatFeatures.kt")
]);

// Standalone Agent and its local tool runner are intentionally retired.
assert.doesNotMatch(main, /private fun ChatScreen\(|runLocalTool\(|private fun ToolsScreen\(/);
assert.doesNotMatch(main, /ToolRegistry|SmartToolRouter|MediaToolEngine|DeveloperToolEngine/);

// Advanced Chat keeps bounded attachment reads and performs them off the UI thread.
assert.match(hub, /withContext\(Dispatchers\.IO\) \{[\s\S]{0,500}readBoundedAttachment\(/);
assert.match(features, /withContext\(Dispatchers\.IO\) \{[\s\S]{0,500}openInputStream\(selected\)/);
assert.match(features, /HubApi\.aiAttachment\(/);
assert.match(features, /HubApi\.aiChat\(/);
assert.match(hub, /AdvanceChatFeaturesPanel\(/);
assert.match(main, /internal fun readBoundedAttachment\(/);

console.log("Advanced Chat attachment IO and managed AI requests stay off the Compose main thread; standalone Agent dispatch is absent.");
