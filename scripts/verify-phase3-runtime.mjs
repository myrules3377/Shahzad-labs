import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";

const read = path => readFileSync(new URL(path, import.meta.url), "utf8");
const workerSource = read("../worker.js");
const adminUi = read("../app/src/main/java/com/shahzad/intelligentai/AdminControlCenter.kt");
const hybridSource = read("../app/src/main/java/com/shahzad/intelligentai/HybridResearchEngine.kt");
const answerPipelineSource = read("../app/src/main/java/com/shahzad/intelligentai/AnswerPipeline.kt");
const brainAnswerSource = read("../app/src/main/java/com/shahzad/intelligentai/BrainAnswerPipeline.kt");
const publicHtmlSource = read("../app/src/main/java/com/shahzad/intelligentai/PublicHtmlSearch.kt");
const evidenceVerifierSource = read("../app/src/main/java/com/shahzad/intelligentai/ResearchEvidenceVerifier.kt");
const researchPolicySource = read("../app/src/main/java/com/shahzad/intelligentai/AdvancedResearchPolicy.kt");
const mainActivitySource = read("../app/src/main/java/com/shahzad/intelligentai/MainActivity.kt");
const selfAwarenessSource = read("../app/src/main/java/com/shahzad/intelligentai/SelfAwarenessCenter.kt");
const sourceRegistry = read("../app/src/main/java/com/shahzad/intelligentai/PublicSourceRegistry.kt");
const trustedSources = read("../app/src/main/java/com/shahzad/intelligentai/TrustedPublicSources.kt");
const internetAssistant = read("../app/src/main/java/com/shahzad/intelligentai/InternetAssistant.kt");

// The retired Worker research API and external search-provider adapters must stay absent.
assert.doesNotMatch(workerSource, /public-research\.js|searchPublicWebMany|\/v1\/research/);
assert.doesNotMatch(workerSource, /BRAVE_SEARCH_API_KEY|TAVILY_API_KEY|EXA_API_KEY/);
assert.equal(existsSync(new URL("../public-research.js", import.meta.url)), false);
assert.doesNotMatch(hybridSource, /HubApi\.request|\/v1\/research|HubApi\.research/);
assert.match(hybridSource, /PublicHtmlSearch\.searchMany/);
assert.match(publicHtmlSource, /TrustedPublicSources\.relevantDomains/);
assert.match(publicHtmlSource, /PublicRobotsPolicy\.allows/);
assert.match(publicHtmlSource, /resolvePublicAddresses/);
assert.match(publicHtmlSource, /isRelevantPage\(query, pageTitle, snippet, cleaned\)/);
assert.match(sourceRegistry, /TrustedPublicSources\.all/);
assert.match(trustedSources, /fun relevantDomains\(query: String,/);
assert.doesNotMatch(internetAssistant, /api\.mymemory\.translated\.net/);

// Preserve App Builder's explicit approval-only safety gate.
assert.ok(workerSource.includes('path==="/v1/app-builder/confirm" && method==="POST"'));
assert.ok(workerSource.includes("if(b.confirmed!==true || b.userConfirmed!==true)"));
assert.ok(workerSource.includes("executionStarted:false"));
assert.match(workerSource, /path==="\/v1\/app-builder\/status" && method==="GET"/);
assert.match(workerSource, /app_builder_workflow_verified/);
assert.match(workerSource, /featureDefaults\[name\]===true/);
assert.match(workerSource, /web_research:true/);
assert.match(workerSource, /ziauddin_academic_research:false/);
assert.match(adminUi, /Web Research Engine \(Master\)/);
assert.match(adminUi, /Ziauddin Board Academic Research \(Master\)/);
assert.match(mainActivitySource, /Confirm plan \(no build action\)/);
assert.match(mainActivitySource, /app_builder_approved_plan_/);
assert.match(mainActivitySource, /GitHub write/i);

// Phase 2: bounded multi-angle direct-page research and truthful source counts.
assert.match(hybridSource, /ResearchSourceIdentity::uniqueByHost/);
assert.match(hybridSource, /Full-page research target not reached/);
assert.match(hybridSource, /PublicWebClient\.canSearchPublicly\(cleanQuestion\)/);
assert.match(hybridSource, /Live research was not requested for this message/);
assert.match(hybridSource, /answer normally using model knowledge and any relevant local-library content/);
assert.match(publicHtmlSource, /searchMany/);
assert.match(publicHtmlSource, /seedOffset = queryIndex \* 50/);
assert.match(publicHtmlSource, /limit = 50/);
assert.match(publicHtmlSource, /queriesLeft/);
assert.match(publicHtmlSource, /directArticleUrl\(query\)/);
assert.match(publicHtmlSource, /fetchCandidatePages/);
assert.match(publicHtmlSource, /robotsAllows\(target, robotsCache\)/);
assert.match(publicHtmlSource, /hasReadableSentence/);
assert.match(publicHtmlSource, /MAX_TOTAL_RESEARCH_SECONDS/);
assert.match(publicHtmlSource, /discoverInternalLinks/);
assert.match(publicHtmlSource, /discoverFeedAndSitemapCandidates/);
assert.match(publicHtmlSource, /parseDiscoveryDocument/);
assert.match(publicHtmlSource, /firstNotNullOfOrNull/);
assert.match(publicHtmlSource, /html\.duckduckgo\.com\/html/);
assert.match(publicHtmlSource, /www\.bing\.com\/search\?format=rss/);
assert.doesNotMatch(publicHtmlSource, /w\/api\.php/);
assert.match(sourceRegistry, /val domainCount: Int get\(\) = allowedDomains\.size/);

// Phase 3: privacy, retrieved-page evidence, distinct-host corroboration, no invented citations.
assert.match(evidenceVerifierSource, /corroboratingSourceCount/);
assert.match(brainAnswerSource, /ResearchEvidenceVerifier\.corroboratingSourceCount/);
assert.match(brainAnswerSource, /source\.sourceType == "public-web-verified"/);
assert.match(brainAnswerSource, /ResearchSourceIdentity\.hostKey/);
assert.match(brainAnswerSource, /Sources used:/);
assert.match(brainAnswerSource, /Evidence cross-check:/);
assert.match(researchPolicySource, /NORMAL_MAX_SOURCES = 12/);
assert.match(researchPolicySource, /ADVANCED_MAX_SOURCES = 24/);
assert.match(researchPolicySource, /PRO_MAX_SOURCES = 50/);
assert.match(researchPolicySource, /ADVANCED_PRO_MAX_SOURCES = 100/);
assert.match(researchPolicySource, /CUSTOM_MAX_SOURCES = 200/);
assert.match(researchPolicySource, /MAX_TOTAL_RESEARCH_SECONDS = 22L/);

// Explicit research selection remains scoped to the current prompt and ordinary questions stay normal.
assert.match(answerPipelineSource, /Research selection is explicit and applies only to the current message/);
assert.match(answerPipelineSource, /do not start or require web research/);
assert.ok(mainActivitySource.includes("allowOnlineSearch = runResearchForThisPrompt"));
assert.ok(mainActivitySource.includes("researchRequested = true"));
assert.ok(mainActivitySource.includes("AdvancedResearchPolicy.shouldRunResearch"));
assert.ok(mainActivitySource.includes("internetModeEnabled || explicitResearchModeForThisPrompt"));
assert.ok(mainActivitySource.includes('vault.get("agent_internet_enabled") != "false"'));
assert.ok(mainActivitySource.includes('Text(source.excerpt.replace'));
const adminPersonalAiSource = read("../app/src/main/java/com/shahzad/intelligentai/AdminPersonalAiScreen.kt");
assert.ok(adminPersonalAiSource.includes("PublicResearchIntent.shouldSearchPublicly(question)"));
assert.ok(adminPersonalAiSource.includes("preferRetrievedSources = researchEnabled"));
assert.ok(adminPersonalAiSource.includes("val researchPrompt = prompt"));

assert.ok(mainActivitySource.includes("strictResearchTargetForThisPrompt"));
assert.ok(mainActivitySource.includes("if (!aiModeEnabled)"));
assert.ok(mainActivitySource.includes("preferRetrievedSources = runResearchForThisPrompt"));
assert.ok(!mainActivitySource.includes("preferRetrievedSources = runResearchForThisPrompt && research.onlineSources.isNotEmpty()"));
assert.ok(mainActivitySource.includes("Selected-site research could not be completed"));
assert.ok(mainActivitySource.includes("Only readable pages from your selected websites count as evidence."));
assert.ok(mainActivitySource.includes("Live research target completed"));
assert.ok(mainActivitySource.includes("Live research incomplete"));
assert.ok(mainActivitySource.includes("BrainAnswerPipeline.answerFromSources"));
assert.ok(mainActivitySource.includes('contentDescription = "Add attachment or research option"'));
assert.ok(mainActivitySource.includes("Add files, photos, camera or research options"));
assert.ok(mainActivitySource.includes("research.onlineSources.isEmpty()"));

// Preserve existing encrypted-hub failure handling and layout checks.
const hubScreenSource = read("../app/src/main/java/com/shahzad/intelligentai/EncryptedHubScreen.kt");
assert.match(hubScreenSource, /captureHubLoadFailure/);
assert.match(hubScreenSource, /Backend connected; partial sync issue/);
assert.match(hubScreenSource, /Arrangement\.spacedBy\(messageSpacingDp, Alignment\.Bottom\)/);
assert.match(hubScreenSource, /HubApi\.messagesWithRetry/);

// Preserve consent-based Self-Awareness policy and admin visibility checks.
assert.match(workerSource, /self_awareness:false/);
assert.match(workerSource, /path==="\/v1\/self-awareness" && method==="GET"/);
assert.match(workerSource, /if\(b\.consent!==true\)/);
assert.match(workerSource, /self_awareness_consent_revoked/);
assert.match(workerSource, /path==="\/v1\/admin\/self-awareness\/policy" && method==="PATCH"/);
assert.match(workerSource, /disallowed fields are purged/);
assert.match(workerSource, /admin_self_awareness_profile_viewed/);
assert.match(adminUi, /User Self-Awareness \(Master\)/);
assert.match(adminUi, /SELF-AWARENESS POLICY ENGINE/);
assert.match(adminUi, /USER SELF-AWARENESS • CONSENT-BASED SUMMARY/);
assert.match(selfAwarenessSource, /explicit consent/);
assert.match(selfAwarenessSource, /Revoke consent & delete my summary/);
assert.match(selfAwarenessSource, /private chat/i);
assert.match(mainActivitySource, /Self Awareness/);

console.log("Phase 3 API-free research, App Builder and Self-Awareness runtime contracts passed.");
