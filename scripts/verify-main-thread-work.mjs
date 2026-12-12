import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const main = await readFile(new URL("../app/src/main/java/com/shahzad/intelligentai/MainActivity.kt", import.meta.url), "utf8");
const lines = main.split("\n");

function assertOffMainThread(pattern, label, lookback = 18, startAt = 0) {
  const matches = [];
  lines.forEach((line, index) => { if (index >= startAt && pattern.test(line)) matches.push(index); });
  assert.ok(matches.length > 0, label + " must remain present");
  for (const index of matches) {
    const from = Math.max(0, index - lookback);
    const context = lines.slice(from, index + 1).join("\n");
    assert.match(context, /withContext\(kotlinx\.coroutines\.Dispatchers\.(?:IO|Default)\)/,
      label + " at MainActivity.kt:" + (index + 1) + " must execute on IO/Default, not Compose Main");
  }
}

const localToolCalls = lines.map((line, index) => ({ line, index }))
  .filter(item => /runLocalTool\(/.test(item.line) && !/private fun runLocalTool\(/.test(item.line));
assert.ok(localToolCalls.length >= 5, "Agent and manual local tool paths must be covered");
for (const item of localToolCalls) {
  const context = lines.slice(Math.max(0, item.index - 18), item.index + 1).join("\n");
  assert.match(context, /withContext\(kotlinx\.coroutines\.Dispatchers\.(?:IO|Default)\)/,
    "runLocalTool at line " + (item.index + 1) + " must not run on Main");
}

assertOffMainThread(/PDDocument\.load\(/, "PDF parsing");
assertOffMainThread(/ZipInputStream\(/, "DOCX decompression");
assertOffMainThread(/CameraAttachmentEncoder\.encodeJpeg\(/, "camera JPEG encoding");
assertOffMainThread(/MediaToolEngine\.(?:analyzeVideoSource|buildSrt|bitrateSuggestion)\(/, "manual media CPU processing");
assert.match(main, /val researchDeferred\s*=\s*scope\.async/,
  "Agent research must be launched asynchronously");
assert.match(main, /GeminiClient\.ask\(/, "Agent must retain the shared AI request pipeline");

console.log("Main-thread regression checks passed: local tools, PDF/DOCX parsing, camera encoding, media CPU work and Agent async research are dispatched away from Compose Main.");
