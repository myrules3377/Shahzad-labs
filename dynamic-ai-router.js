const PRIVATE_V4 = [
  /^10\./, /^127\./, /^169\.254\./, /^192\.168\./,
  /^172\.(1[6-9]|2\d|3[01])\./, /^0\./
];
const BLOCKED_HOSTS = new Set(["localhost","metadata.google.internal","metadata","instance-data"]);

export function validateProviderEndpoint(raw, protocol, allowedHosts = []) {
  let url;
  try { url = new URL(String(raw || "")); } catch { throw new Error("PROVIDER_ENDPOINT_INVALID"); }
  const host = url.hostname.toLowerCase().replace(/^\[|\]$/g, "").replace(/\.$/, "");
  const mode = String(protocol || "").toUpperCase();
  const blockedSuffixes = [".localhost", ".local", ".internal", ".test", ".invalid", ".example", ".onion", ".arpa", ".lan", ".home"];
  const isIpLiteral = host.includes(":") || /^\d{1,3}(?:\.\d{1,3}){3}$/.test(host);
  const blocked = BLOCKED_HOSTS.has(host) || blockedSuffixes.some(s => host.endsWith(s)) ||
    PRIVATE_V4.some(re => re.test(host)) || host === "::1" || host.startsWith("fc") ||
    host.startsWith("fd") || host.startsWith("fe80:");
  const protocolHostAllowed =
    (mode === "GEMINI" && host === "generativelanguage.googleapis.com") ||
    (mode === "GROQ" && host === "api.groq.com") ||
    ((mode === "OPENAI_COMPATIBLE" || mode === "CUSTOM") && allowedHosts.includes(host));
  if (url.protocol !== "https:" || url.username || url.password || url.hash || url.search ||
      blocked || isIpLiteral || !host.includes(".") || !protocolHostAllowed) {
    throw new Error("PROVIDER_ENDPOINT_BLOCKED");
  }
  return url;
}

function extractText(data, protocol) {
  if (protocol === "GEMINI") return (data.candidates?.[0]?.content?.parts || []).map(x => x.text || "").join("\n").trim();
  return String(data.choices?.[0]?.message?.content || data.output_text || data.response || "").trim();
}

export async function callDynamicProvider(provider, apiKey, prompt, allowedHosts = []) {
  const protocol = String(provider.protocol || "").toUpperCase();
  if (!["GEMINI","GROQ","OPENAI_COMPATIBLE","CUSTOM"].includes(protocol)) throw new Error("PROVIDER_PROTOCOL_UNSUPPORTED");
  const endpoint = validateProviderEndpoint(provider.endpoint_url, protocol, allowedHosts);
  const model = String(provider.model_name || "").trim();
  if (!model || model.length > 160) throw new Error("PROVIDER_MODEL_INVALID");
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort("provider_timeout"), 4000);
  try {
    let url = endpoint.toString();
    let headers = { "content-type": "application/json" };
    let body;
    if (protocol === "GEMINI") {
      url = url.includes("{model}") ? url.replaceAll("{model}", encodeURIComponent(model)) : url;
      if (!url.includes(":generateContent")) url = url.replace(/\/$/, "") + "/models/" + encodeURIComponent(model) + ":generateContent";
      if (apiKey) headers["x-goog-api-key"] = apiKey;
      body = JSON.stringify({ contents: [{ role: "user", parts: [{ text: prompt }] }], generationConfig: { maxOutputTokens: 2048, temperature: 0.3 } });
    } else {
      if (apiKey) headers.authorization = "Bearer " + apiKey;
      if (!/\/chat\/completions(?:\?|$)/.test(url)) url = url.replace(/\/$/, "") + "/chat/completions";
      body = JSON.stringify({ model, messages: [{ role: "user", content: prompt }], temperature: 0.3, max_tokens: 4096 });
    }
    const response = await fetch(url, { method: "POST", headers, body, signal: controller.signal, redirect: "error" });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) throw Object.assign(new Error("PROVIDER_HTTP_ERROR"), { status: response.status });
    const text = extractText(data, protocol);
    if (!text) throw new Error("PROVIDER_EMPTY_RESPONSE");
    const reportedTokens = protocol === "GEMINI"
      ? Number(data.usageMetadata?.totalTokenCount)
      : Number(data.usage?.total_tokens);
    return { text, tokens: Number.isSafeInteger(reportedTokens) && reportedTokens >= 0 ? reportedTokens : null };
  } finally {
    clearTimeout(timer);
  }
}
