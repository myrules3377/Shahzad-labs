import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";

const read = path => readFileSync(new URL(path, import.meta.url), "utf8");
const worker = read("../worker.js");
const hybrid = read("../app/src/main/java/com/shahzad/intelligentai/HybridResearchEngine.kt");
const htmlSearch = read("../app/src/main/java/com/shahzad/intelligentai/PublicHtmlSearch.kt");
const brain = read("../app/src/main/java/com/shahzad/intelligentai/BrainAnswerPipeline.kt");
const internet = read("../app/src/main/java/com/shahzad/intelligentai/InternetAssistant.kt");

// The legacy Worker research route and its external search-provider adapters are retired.
assert.doesNotMatch(worker, /public-research\.js|searchPublicWebMany|\/v1\/research/);
assert.doesNotMatch(worker, /BRAVE_SEARCH_API_KEY|TAVILY_API_KEY|EXA_API_KEY/);
assert.equal(existsSync(new URL("../public-research.js", import.meta.url)), false);

// Research now discovers and retrieves only ordinary public HTTPS pages in Android.
assert.doesNotMatch(hybrid, /HubApi\.request|\/v1\/research|HubApi\.research/);
assert.match(hybrid, /PublicHtmlSearch\.searchMany/);
assert.match(htmlSearch, /TrustedPublicSources\.relevantDomains/);
assert.match(htmlSearch, /PublicRobotsPolicy\.allows/);
assert.match(htmlSearch, /resolvePublicAddresses/);
assert.match(htmlSearch, /isRelevantPage\(query, title, "", cleaned\)/);
assert.match(brain, /PublicHtmlSearch\.searchMany/);
assert.doesNotMatch(internet, /api\.mymemory\.translated\.net/);

console.log("Phase 3 API-free direct-page research checks passed.");
