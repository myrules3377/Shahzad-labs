import { readdirSync, readFileSync, statSync } from "node:fs";
import { join, extname } from "node:path";
import assert from "node:assert/strict";

const forbidden = ["advance", "chat"].join(" ");
const roots = ["app", "docs", "migrations", "scripts", ".github", "worker.js", "wrangler.toml", "package.json"];
const textExtensions = new Set([".kt", ".java", ".xml", ".js", ".mjs", ".sql", ".md", ".toml", ".json", ".gradle", ".kts", ".yml", ".yaml", ".properties"]);
const matches = [];
function scan(path) {
  const stat = statSync(path);
  if (stat.isDirectory()) {
    for (const name of readdirSync(path)) {
      if ([".git", "node_modules", "build", ".gradle"].includes(name)) continue;
      scan(join(path, name));
    }
    return;
  }
  if (path.endsWith("worker.js") || textExtensions.has(extname(path))) {
    const content = readFileSync(path, "utf8").toLowerCase();
    if (content.includes(forbidden)) matches.push(path);
  }
}
for (const root of roots) {
  try { scan(root); } catch {}
}
assert.deepEqual(matches, [], "Retired legacy chat-module label must not appear in UI, source, resources, Worker, docs, or configuration.");
console.log("Legacy chat-module label absence check passed.");
