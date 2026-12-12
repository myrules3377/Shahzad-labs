import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const read = path => readFileSync(new URL(path, import.meta.url), "utf8");
const hybrid = read("../app/src/main/java/com/shahzad/intelligentai/HybridResearchEngine.kt");
const search = read("../app/src/main/java/com/shahzad/intelligentai/PublicHtmlSearch.kt");
const internet = read("../app/src/main/java/com/shahzad/intelligentai/InternetAssistant.kt");
const gemini = read("../app/src/main/java/com/shahzad/intelligentai/GeminiClient.kt");
const brain = read("../app/src/main/java/com/shahzad/intelligentai/BrainAnswerPipeline.kt");
const main = read("../app/src/main/java/com/shahzad/intelligentai/MainActivity.kt");
const admin = read("../app/src/main/java/com/shahzad/intelligentai/AdminPersonalAiScreen.kt");
const settings = read("../app/src/main/java/com/shahzad/intelligentai/AdvancedWebResearchSettingsCard.kt");

assert.doesNotMatch(hybrid, /HubApi\.request|\/v1\/research|HubApi\.research/);
assert.match(hybrid, /API-free research contract/);
assert.match(search, /TrustedPublicSources\.relevantDomains/);
assert.match(search, /seedOffset = queryIndex \* 50/);
assert.match(search, /queriesLeft/);
assert.match(search, /robotsAllows\(target, robotsCache\)/);
assert.match(search, /resolvePublicAddresses/);
assert.match(search, /isRelevantPage\(query, pageTitle, snippet, cleaned\)/);
assert.match(search, /discoverSearchCandidates\(query, searchDiscoveryDeadline\)/);
assert.match(search, /parseSearchResults\(response\.body, response\.finalUrl\)/);
assert.match(search, /html\.duckduckgo\.com\/html/);
assert.match(search, /parseBingRssResults/);
assert.match(search, /www\.bing\.com\/search\?format=rss/);
assert.match(search, /fetchRelevantPage\(candidate\.first, candidate\.second, candidate\.third, query\)/);
assert.match(main, /agent_internet_enabled"\) != "false"/);
assert.match(main, /Text\(source\.excerpt\.replace/);
assert.match(main, /retrievedSourceLimit = AdvancedResearchPolicy\.maxSources\(selectedResearchMode\)/);
assert.match(admin, /PublicResearchIntent\.shouldSearchPublicly\(question\)/);
assert.match(admin, /preferRetrievedSources = researchEnabled/);
assert.match(admin, /val researchPrompt = prompt/);
assert.match(settings, /vault\.put\("agent_internet_enabled", next\.toString\(\)\)/);

assert.match(brain, /PublicHtmlSearch\.searchMany/);
assert.doesNotMatch(brain, /text = listOf\(page\.snippet/);
assert.doesNotMatch(hybrid, /excerpt = listOf\(page\.snippet/);
assert.doesNotMatch(internet, /api\.mymemory\.translated\.net/);
assert.doesNotMatch(gemini, /api\.mymemory\.translated\.net/);
assert.match(internet, /No external translation API was contacted/);
assert.match(gemini, /Offline translation model is not installed/);
assert.match(gemini, /translationIntent/);

console.log("API-free public research and local fallback contract checks passed.");
