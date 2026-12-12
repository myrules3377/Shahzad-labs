import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const read = path => readFileSync(new URL(path, import.meta.url), "utf8");
const hybrid = read("../app/src/main/java/com/shahzad/intelligentai/HybridResearchEngine.kt");
const search = read("../app/src/main/java/com/shahzad/intelligentai/PublicHtmlSearch.kt");
const internet = read("../app/src/main/java/com/shahzad/intelligentai/InternetAssistant.kt");
const gemini = read("../app/src/main/java/com/shahzad/intelligentai/GeminiClient.kt");
const brain = read("../app/src/main/java/com/shahzad/intelligentai/BrainAnswerPipeline.kt");

assert.doesNotMatch(hybrid, /HubApi\.request|\/v1\/research|HubApi\.research/);
assert.match(hybrid, /API-free research contract/);
assert.match(search, /TrustedPublicSources\.relevantDomains/);
assert.match(search, /seedOffset = queryIndex \* 50/);
assert.match(search, /queriesLeft/);
assert.match(search, /robotsAllows\(target, robotsCache\)/);
assert.match(search, /resolvePublicAddresses/);
assert.match(search, /isRelevantPage\(query, pageTitle, snippet, cleaned\)/);
assert.match(search, /discoverSearchCandidates\(query, searchDiscoveryDeadline\)/);
assert.match(search, /parseSearchResults\(html, baseUrl\)/);
assert.match(search, /html\\.duckduckgo\\.com\\/html/);
assert.match(brain, /PublicHtmlSearch\.searchMany/);
assert.doesNotMatch(brain, /text = listOf\(page\.snippet/);
assert.doesNotMatch(hybrid, /excerpt = listOf\(page\.snippet/);
assert.doesNotMatch(internet, /api\.mymemory\.translated\.net/);
assert.doesNotMatch(gemini, /api\.mymemory\.translated\.net/);
assert.match(internet, /No external translation API was contacted/);
assert.match(gemini, /Offline translation model is not installed/);
assert.match(gemini, /translationIntent/);

console.log("API-free public research and local fallback contract checks passed.");
