import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const main = await readFile(new URL("../app/src/main/java/com/shahzad/intelligentai/MainActivity.kt", import.meta.url), "utf8");
const lines = main.split("\n");

function assertOffMainThread(pattern, label, lookback = 18, startAt = 0) {
  const matches = [];
  lines.forEach((line, index) => { if (index >= startAt && pattern.test(line)) matches.push(index); });
  assert.ok(matches.length > 0, label + " must remain present");
  for (const index of matches) {
    const context = lines.slice(Math.max(0, index - lookback), index + 1).join("\n");
    assert.match(context, /withContext\(kotlinx\.coroutines\.Dispatchers\.(?:IO|Default)\)/,
      label + " at MainActivity.kt:" + (index + 1) + " must execute away from Compose Main");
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

assertOffMainThread(/PDDocument\.load\(/, "PDF parsing", 40);
assertOffMainThread(/ZipInputStream\(/, "DOCX decompression");
assertOffMainThread(/CameraAttachmentEncoder\.encodeJpeg\(/, "camera JPEG encoding");

const toolsScreenAt = lines.findIndex(line => line.includes("private fun ToolsScreen("));
assert.ok(toolsScreenAt >= 0, "manual tools screen must exist");
assertOffMainThread(/MediaToolEngine\.(?:analyzeVideoSource|buildSrt|bitrateSuggestion)\(/,
  "manual media CPU processing", 18, toolsScreenAt);

const boundedReaderLine = lines.findIndex(line => line.includes("internal fun readBoundedAttachment("));
const boundedReaderEnd = lines.findIndex((line, index) => index > boundedReaderLine && line.startsWith("private fun savedStudyDocuments("));
for (const [index, line] of lines.entries()) {
  if (index >= boundedReaderLine && index <= boundedReaderEnd) continue;
  if (/contentResolver\.(?:getType|query|openInputStream|takePersistableUriPermission)\(/.test(line)) {
    const context = lines.slice(Math.max(0, index - 50), index + 1).join("\n");
    assert.match(context, /withContext\(kotlinx\.coroutines\.Dispatchers\.IO\)/,
      "ContentResolver I/O at line " + (index + 1) + " must not run on Compose Main");
  }
}

assert.match(main, /val researchDeferred\s*=\s*scope\.async/,
  "Agent research must be launched asynchronously");
assert.match(main, /GeminiClient\.ask\(/, "Agent must retain the shared AI request pipeline");

console.log("Main-thread regression checks passed: local tools, PDF/DOCX parsing, camera encoding, media CPU work and ContentResolver I/O are dispatched away from Compose Main.");
