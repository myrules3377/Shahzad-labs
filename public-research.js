import { buildStudentSearchQuery, isCatalogSource } from "./student-source-catalog.js";

const SEARCH_ENDPOINT = "https://html.duckduckgo.com/html/";
const MAX_QUERY_LENGTH = 500;
const MAX_RESPONSE_BYTES = 1_000_000;

export function sanitizeResearchQuery(raw) {
  const query = String(raw || "").replace(/\s+/g, " ").trim().slice(0, MAX_QUERY_LENGTH);
  if (!query) return { query: "", blocked: false };
  const sensitive = [
    /[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/i,
    /\b(password|passcode|pin|api[_ -]?key|access[_ -]?token|refresh[_ -]?token|client[_ -]?secret|private[_ -]?key|authorization)\b\s*(?:is|=|:|：)\s*\S+/i,
    /\b(my\s+)?(phone(?:\s+number)?|mobile(?:\s+number)?|home\s+address|email(?:\s+address)?|cnic|national\s+id|passport(?:\s+number)?)\b\s*(?:is|=|:|：)\s*[^\n,;]{3,}/i,
    /\b(cnic|national\s+id|passport|account\s+number|card\s+number)\b\s*(?:is|=|:|#)?\s*[A-Z0-9-]{6,}/i,
    /\b(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[0-9A-Za-z_-]{25,}|sk-[A-Za-z0-9_-]{20,})/
  ];
  return { query, blocked: sensitive.some(pattern => pattern.test(query)) };
}

function decodeEntities(value) {
  return String(value || "")
    .replace(/&amp;/gi, "&").replace(/&quot;/gi, '"').replace(/&#39;|&apos;/gi, "'")
    .replace(/&lt;/gi, "<").replace(/&gt;/gi, ">")
    .replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n)))
    .replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCodePoint(parseInt(n, 16)));
}

function cleanText(value, limit) {
  return decodeEntities(String(value || "").replace(/<[^>]*>/g, " "))
    .replace(/\s+/g, " ").trim().slice(0, limit);
}

function safeSourceUrl(raw) {
  try {
    let url = new URL(raw, SEARCH_ENDPOINT);
    if (url.hostname === "duckduckgo.com" || url.hostname.endsWith(".duckduckgo.com")) {
      const target = url.searchParams.get("uddg");
      if (!target) return null;
      url = new URL(target);
    }
    const host = url.hostname.toLowerCase().replace(/^\[|\]$/g, "");
    if (url.protocol !== "https:" || url.username || url.password || url.port && url.port !== "443" ||
        host === "localhost" || host.endsWith(".localhost") || host.endsWith(".local") ||
        host.endsWith(".internal") || host.endsWith(".test") || host.endsWith(".invalid") ||
        host.endsWith(".example") || host.endsWith(".lan") || host.endsWith(".home") ||
        host.includes(":") || /^\d+(?:\.\d+){0,3}$/.test(host) ||
        !host.includes(".") || host.startsWith(".") || host.endsWith(".")) return null;
    url.hash = "";
    return url.toString();
  } catch {
    return null;
  }
}

async function readBoundedText(response, maxBytes) {
  if (Number(response.headers.get("content-length") || 0) > maxBytes) throw new Error("RESEARCH_RESPONSE_TOO_LARGE");
  if (!response.body) return (await response.text()).slice(0, maxBytes);
  const reader = response.body.getReader();
  const chunks = [];
  let total = 0;
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > maxBytes) {
        await reader.cancel();
        throw new Error("RESEARCH_RESPONSE_TOO_LARGE");
      }
      chunks.push(value);
    }
  } finally {
    try { reader.releaseLock(); } catch {}
  }
  const joined = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) { joined.set(chunk, offset); offset += chunk.byteLength; }
  return new TextDecoder("utf-8", { fatal: false }).decode(joined);
}

function extractResultCards(html, maxResults, allowedDomains = []) {
  const anchors = [];
  const anchorPattern = /<a\b([^>]*)>([\s\S]*?)<\/a>/gi;
  let match;
  while ((match = anchorPattern.exec(html)) !== null) {
    const attrs = match[1];
    const cls = attrs.match(/\bclass\s*=\s*["']([^"']*)["']/i)?.[1] || "";
    if (!/(?:^|\s)result__a(?:\s|$)/.test(cls)) continue;
    const href = attrs.match(/\bhref\s*=\s*["']([^"']+)["']/i)?.[1] || "";
    const url = safeSourceUrl(decodeEntities(href));
    const title = cleanText(match[2], 180);
    if (url && title) anchors.push({ url, title });
  }

  const snippets = [];
  const snippetPattern = /<([a-z][a-z0-9]*)\b(?=[^>]*\bclass\s*=\s*["'][^"']*\bresult__snippet\b[^"']*["'])[^>]*>([\s\S]*?)<\/\1>/gi;
  while ((match = snippetPattern.exec(html)) !== null) {
    const snippet = cleanText(match[2], 600);
    if (snippet) snippets.push(snippet);
  }

  const seen = new Set();
  const unique = anchors.filter(item => {
    const key = new URL(item.url).origin + new URL(item.url).pathname;
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
  // Prefer trusted student catalog domains, but never exclude other public results.
  const results = unique.map((item, index) => ({
    title: item.title,
    url: item.url,
    snippet: snippets[index] || "",
    extract: "",
    publishedAt: null,
    sourceType: "public-search-result"
  }));
  results.sort((a, b) => Number(isCatalogSource(b.url, allowedDomains)) - Number(isCatalogSource(a.url, allowedDomains)));
  return results.slice(0, maxResults);
}

function structuredResults(items, maxResults) {
  if (!Array.isArray(items)) return [];
  const seen = new Set();
  return items.slice(0, Math.min(10, maxResults)).map(item => {
    const url = safeSourceUrl(item?.url || "");
    const title = cleanText(item?.title || "", 180);
    const snippet = cleanText(item?.description || item?.snippet || "", 1600);
    if (!url || !title || !snippet) return null;
    const key = new URL(url).origin + new URL(url).pathname;
    if (seen.has(key)) return null;
    seen.add(key);
    return {
      title, url, snippet, extract: "",
      publishedAt: item?.lastModified || item?.publishedAt || null,
      sourceType: "public-web-search-snippet"
    };
  }).filter(Boolean);
}

function xmlValue(block, tag, limit) {
  const match = String(block || "").match(new RegExp("<" + tag + "\\b[^>]*>([\\s\\S]*?)<\\/" + tag + ">", "i"));
  return match ? cleanText(match[1], limit) : "";
}

function extractBingResults(xml, maxResults) {
  const results = [];
  const itemPattern = /<item\b[^>]*>([\s\S]*?)<\/item>/gi;
  let match;
  while ((match = itemPattern.exec(xml)) !== null && results.length < maxResults) {
    const url = safeSourceUrl(xmlValue(match[1], "link", 2000));
    const title = xmlValue(match[1], "title", 180);
    const snippet = xmlValue(match[1], "description", 1000);
    if (url && title) results.push({
      title, url, snippet, extract: "", publishedAt: null,
      sourceType: "public-search-result"
    });
  }
  return results;
}

async function bounded(promise, timeoutMs) {
  let timer;
  try {
    return await Promise.race([
      promise,
      new Promise((_, reject) => {
        timer = setTimeout(() => reject(new Error("RESEARCH_PROVIDER_TIMEOUT")), timeoutMs);
      })
    ]);
  } finally {
    clearTimeout(timer);
  }
}

async function searchDuckDuckGo(query, options, maxResults, timeoutMs) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort("research_timeout"), timeoutMs);
  try {
    const endpoint = new URL(SEARCH_ENDPOINT);
    endpoint.searchParams.set("q", query);
    const fetchImpl = options.fetchImpl || fetch;
    const response = await fetchImpl(endpoint.toString(), {
      method: "GET",
      headers: { "accept": "text/html", "user-agent": "ShahzadPremiumResearch/2.0" },
      redirect: "error",
      signal: controller.signal
    });
    if (!response.ok) throw new Error("RESEARCH_UPSTREAM_UNAVAILABLE");
    if (!String(response.headers.get("content-type") || "").toLowerCase().includes("text/html")) {
      throw new Error("RESEARCH_CONTENT_TYPE_UNSUPPORTED");
    }
    const html = await readBoundedText(response, Math.min(MAX_RESPONSE_BYTES, Number(options.maxBytes) || MAX_RESPONSE_BYTES));
    return extractResultCards(html, maxResults);
  } catch (error) {
    if (error?.name === "AbortError") throw new Error("RESEARCH_TIMEOUT");
    throw error;
  } finally {
    clearTimeout(timer);
  }
}

async function searchBing(query, options, maxResults, timeoutMs) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort("research_timeout"), timeoutMs);
  try {
    const endpoint = new URL("https://www.bing.com/search");
    endpoint.searchParams.set("format", "rss");
    endpoint.searchParams.set("count", String(Math.min(10, maxResults)));
    endpoint.searchParams.set("q", query);
    const response = await (options.fetchImpl || fetch)(endpoint.toString(), {
      method: "GET",
      headers: { "accept": "application/rss+xml,application/xml,text/xml", "user-agent": "ShahzadPremiumResearch/2.0" },
      redirect: "error",
      signal: controller.signal
    });
    if (!response.ok) throw new Error("RESEARCH_UPSTREAM_UNAVAILABLE");
    const type = String(response.headers.get("content-type") || "").toLowerCase();
    if (!type.includes("xml") && !type.includes("rss") && !type.includes("text/plain")) {
      throw new Error("RESEARCH_CONTENT_TYPE_UNSUPPORTED");
    }
    const xml = await readBoundedText(response, Math.min(MAX_RESPONSE_BYTES, Number(options.maxBytes) || MAX_RESPONSE_BYTES));
    return extractBingResults(xml, maxResults);
  } catch (error) {
    if (error?.name === "AbortError") throw new Error("RESEARCH_TIMEOUT");
    throw error;
  } finally {
    clearTimeout(timer);
  }
}

export async function searchPublicWeb(rawQuery, options = {}) {
  const safe = sanitizeResearchQuery(rawQuery);
  if (!safe.query) throw new Error("RESEARCH_QUERY_REQUIRED");
  if (safe.blocked) return {
    results: [], blockedForPrivacy: true, searchProvider: "none",
    providerAttempts: [], fetchedAt: new Date().toISOString()
  };

  const researchPlan = buildStudentSearchQuery(safe.query);
  const maxResults = Math.min(8, Math.max(1, Number(options.maxResults) || 8));
  const timeoutMs = Math.min(12000, Math.max(1000, Number(options.timeoutMs) || 9000));
  const providerAttempts = [];
  const aiBinding = options.aiBinding;
  const providers = Array.isArray(options.providers) ? options.providers : ["ceramic", "exa", "linkup"];

  // Try structured Cloudflare Web Search providers concurrently. Sequential 4-second
  // attempts could consume the entire Android client's 8-second HTTP timeout before
  // any result was returned. One shared bounded window keeps the preferred route fast.
  if (aiBinding && typeof aiBinding.websearch === "function") {
    const providerWindowMs = Math.min(3000, timeoutMs);
    const outcomes = await Promise.all(providers.map(async provider => {
      try {
        const response = await bounded(
          aiBinding.websearch({
            gatewayId: String(options.gatewayId || "default"),
            query: researchPlan.query,
            provider,
            limit: maxResults
          }),
          providerWindowMs
        );
        if (!response || response.ok === false) throw new Error("RESEARCH_PROVIDER_UNAVAILABLE");
        const payload = await response.json();
        const results = structuredResults(payload?.items, maxResults);
        return { provider, results, status: results.length ? "success" : "empty" };
      } catch (error) {
        const message = String(error?.message || "");
        const status = message === "RESEARCH_PROVIDER_TIMEOUT" ? "timeout" :
          /unsupported_runtime/i.test(message) ? "unsupported_runtime" : "unavailable";
        return { provider, results: [], status };
      }
    }));
    outcomes.forEach(({ provider, status }) => providerAttempts.push({ provider, status }));
    const winner = outcomes.find(outcome => outcome.results.length);
    if (winner) return {
      results: winner.results, blockedForPrivacy: false,
      searchProvider: "Cloudflare Web Search (" + winner.provider + ")",
      researchCategory: researchPlan.category,
      trustedSourceDomains: researchPlan.domains,
      providerAttempts,
      fallbackUsed: false,
      fetchedAt: new Date().toISOString()
    };
  } else {
    providerAttempts.push({ provider: "cloudflare-web-search", status: "binding_unavailable" });
  }

  // Public fallbacks also run concurrently. Search-result snippets remain discovery
  // leads only; Android must open and validate the actual selected-site pages.
  const fallbackWindowMs = Math.min(2500, timeoutMs);
  const fallbackOutcomes = await Promise.all([
    (async () => {
      try {
        const results = await searchDuckDuckGo(researchPlan.query, options, maxResults, fallbackWindowMs);
        return { provider: "duckduckgo-html", results, status: results.length ? "success" : "empty" };
      } catch (error) {
        const status = error?.message === "RESEARCH_TIMEOUT" ? "timeout" :
          error?.message === "RESEARCH_RESPONSE_TOO_LARGE" ? "response_too_large" :
          error?.message === "RESEARCH_CONTENT_TYPE_UNSUPPORTED" ? "unsupported_content_type" : "unavailable";
        return { provider: "duckduckgo-html", results: [], status };
      }
    })(),
    (async () => {
      try {
        const results = await searchBing(researchPlan.query, options, maxResults, fallbackWindowMs);
        return { provider: "bing-rss", results, status: results.length ? "success" : "empty" };
      } catch (error) {
        const status = error?.message === "RESEARCH_TIMEOUT" ? "timeout" :
          error?.message === "RESEARCH_RESPONSE_TOO_LARGE" ? "response_too_large" :
          error?.message === "RESEARCH_CONTENT_TYPE_UNSUPPORTED" ? "unsupported_content_type" : "unavailable";
        return { provider: "bing-rss", results: [], status };
      }
    })()
  ]);
  fallbackOutcomes.forEach(({ provider, status }) => providerAttempts.push({ provider, status }));
  const fallbackWinner = fallbackOutcomes.find(outcome => outcome.results.length);
  if (fallbackWinner) return {
    results: fallbackWinner.results, blockedForPrivacy: false,
    searchProvider: fallbackWinner.provider === "bing-rss" ? "Bing RSS" : "DuckDuckGo",
    researchCategory: researchPlan.category,
    trustedSourceDomains: researchPlan.domains,
    providerAttempts, fallbackUsed: true,
    fetchedAt: new Date().toISOString()
  };

  return {
    results: [], blockedForPrivacy: false, searchProvider: "none",
    researchCategory: researchPlan.category,
    trustedSourceDomains: researchPlan.domains,
    providerAttempts, fallbackUsed: true,
    fetchedAt: new Date().toISOString(),
    warning: "All configured public-search providers returned no usable results or were unavailable."
  };
}
