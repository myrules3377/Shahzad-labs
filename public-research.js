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
    if (url && title && (!allowedDomains.length || isCatalogSource(url, allowedDomains))) anchors.push({ url, title });
  }

  const snippets = [];
  const snippetPattern = /<([a-z][a-z0-9]*)\b(?=[^>]*\bclass\s*=\s*["'][^"']*\bresult__snippet\b[^"']*["'])[^>]*>([\s\S]*?)<\/\1>/gi;
  while ((match = snippetPattern.exec(html)) !== null) {
    const snippet = cleanText(match[2], 600);
    if (snippet) snippets.push(snippet);
  }

  const seen = new Set();
  return anchors.filter(item => {
    const key = new URL(item.url).origin + new URL(item.url).pathname;
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  }).slice(0, maxResults).map((item, index) => ({
    title: item.title,
    url: item.url,
    snippet: snippets[index] || "",
    extract: "",
    publishedAt: null,
    sourceType: "public-search-result"
  }));
}

export async function searchPublicWeb(rawQuery, options = {}) {
  const safe = sanitizeResearchQuery(rawQuery);
  if (!safe.query) throw new Error("RESEARCH_QUERY_REQUIRED");
  if (safe.blocked) return { results: [], blockedForPrivacy: true, searchProvider: "DuckDuckGo", fetchedAt: new Date().toISOString() };

  const researchPlan = buildStudentSearchQuery(safe.query);
  const controller = new AbortController();
  const timeoutMs = Math.min(5000, Math.max(1000, Number(options.timeoutMs) || 4500));
  const timer = setTimeout(() => controller.abort("research_timeout"), timeoutMs);
  try {
    const endpoint = new URL(SEARCH_ENDPOINT);
    endpoint.searchParams.set("q", researchPlan.query);
    const fetchImpl = options.fetchImpl || fetch;
    const response = await fetchImpl(endpoint.toString(), {
      method: "GET",
      headers: { "accept": "text/html", "user-agent": "ShahzadPremiumResearch/1.0" },
      redirect: "error",
      signal: controller.signal
    });
    if (!response.ok) throw new Error("RESEARCH_UPSTREAM_UNAVAILABLE");
    if (!String(response.headers.get("content-type") || "").toLowerCase().includes("text/html")) {
      throw new Error("RESEARCH_CONTENT_TYPE_UNSUPPORTED");
    }
    const html = await readBoundedText(response, Math.min(MAX_RESPONSE_BYTES, Number(options.maxBytes) || MAX_RESPONSE_BYTES));
    const results = extractResultCards(html, Math.min(8, Math.max(1, Number(options.maxResults) || 8)), researchPlan.domains);
    return {
      results,
      blockedForPrivacy: false,
      searchProvider: "DuckDuckGo",
      researchCategory: researchPlan.category,
      trustedSourceDomains: researchPlan.domains,
      fetchedAt: new Date().toISOString(),
      warning: results.length ? null : "No usable public search results were returned."
    };
  } catch (error) {
    if (error?.name === "AbortError") throw new Error("RESEARCH_TIMEOUT");
    if (["RESEARCH_RESPONSE_TOO_LARGE", "RESEARCH_CONTENT_TYPE_UNSUPPORTED", "RESEARCH_UPSTREAM_UNAVAILABLE"].includes(error?.message)) throw error;
    throw new Error("RESEARCH_UPSTREAM_UNAVAILABLE");
  } finally {
    clearTimeout(timer);
  }
}
