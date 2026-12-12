const PRIVATE_V4 = [
  /^10\./, /^127\./, /^169\.254\./, /^192\.168\./,
  /^172\.(1[6-9]|2\d|3[01])\./, /^0\./
];
const BLOCKED_HOSTS = new Set(["localhost","metadata.google.internal","metadata","instance-data"]);

export function validateProviderEndpoint(raw, protocol, allowedHosts = []) {
  let url;
  try { url = new URL(String(raw || "")); } catch { throw new Error("PROVIDER_ENDPOINT_INVALID"); }
  const rawHost = url.hostname.toLowerCase().replace(/^\[|\]$/g, "");
  const hasTrailingDot = rawHost.endsWith(".");
  const host = rawHost.replace(/\.$/, "");
  const mode = String(protocol || "").toUpperCase();
  const blockedSuffixes = [".localhost", ".local", ".internal", ".test", ".invalid", ".example", ".onion", ".arpa", ".lan", ".home"];
  const isIpLiteral = host.includes(":") || /^\d+(?:\.\d+){0,3}$/.test(host);
  const labels = host.split(".");
  const validDnsName = labels.length >= 2 && labels.every(label =>
    label.length >= 1 && label.length <= 63 &&
    /^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?$/.test(label)
  );
  const blocked = BLOCKED_HOSTS.has(host) || blockedSuffixes.some(s => host.endsWith(s)) ||
    PRIVATE_V4.some(re => re.test(host)) || hasTrailingDot ||
    labels[labels.length - 1]?.length < 2;
  const approvedHosts = allowedHosts.map(value => String(value).toLowerCase().replace(/\.$/, ""));
  // Never advertise native Anthropic or Cloudflare REST endpoints as OpenAI-compatible.
  const explicitlyUnsupportedNativeHost = host === "api.anthropic.com" || host === "api.cloudflare.com";
  const protocolHostAllowed = !explicitlyUnsupportedNativeHost && (
    (mode === "GEMINI" && host === "generativelanguage.googleapis.com") ||
    (mode === "GROQ" && host === "api.groq.com") ||
    (mode === "XAI" && host === "api.x.ai") ||
    ((mode === "OPENAI_COMPATIBLE" || mode === "CUSTOM") && approvedHosts.includes(host))
  );
  if (url.protocol !== "https:" || (url.port && url.port !== "443") ||
      url.username || url.password || url.hash || url.search ||
      blocked || isIpLiteral || !validDnsName || !protocolHostAllowed) {
    throw new Error("PROVIDER_ENDPOINT_BLOCKED");
  }
  return url;
}

export function validateAiAttachment(mimeType, data, maxBytes = 15 * 1024 * 1024) {
  const type = String(mimeType || "").toLowerCase();
  const encoded = String(data || "");
  const allowed = new Set(["image/jpeg", "image/png", "image/webp", "image/gif", "application/pdf"]);
  if (!allowed.has(type)) throw new Error("AI_ATTACHMENT_MIME_UNSUPPORTED");
  if (!encoded || encoded.length > Math.ceil(maxBytes * 4 / 3) + 8 ||
      !/^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$/.test(encoded)) {
    throw new Error("AI_ATTACHMENT_DATA_INVALID");
  }
  let binary;
  try { binary = atob(encoded); } catch { throw new Error("AI_ATTACHMENT_DATA_INVALID"); }
  if (binary.length === 0 || binary.length > maxBytes) throw new Error("AI_ATTACHMENT_TOO_LARGE");
  const bytes = Array.from(binary.slice(0, 12), char => char.charCodeAt(0));
  const starts = values => values.every((value, index) => bytes[index] === value);
  const validMagic =
    (type === "image/jpeg" && starts([0xff, 0xd8, 0xff]) ) ||
    (type === "image/png" && starts([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])) ||
    (type === "image/webp" && starts([0x52, 0x49, 0x46, 0x46]) && bytes[8] === 0x57 && bytes[9] === 0x45 && bytes[10] === 0x42 && bytes[11] === 0x50) ||
    (type === "image/gif" && (binary.startsWith("GIF87a") || binary.startsWith("GIF89a"))) ||
    (type === "application/pdf" && binary.startsWith("%PDF-"));
  if (!validMagic) throw new Error("AI_ATTACHMENT_MIME_MISMATCH");
  return { mimeType: type, data: encoded, byteLength: binary.length };
}

export function selectRotatingProviders(providers, offset, maxAttempts = 3) {
  if (!Array.isArray(providers) || providers.length === 0 ||
      !Number.isSafeInteger(offset) || offset < 0 ||
      !Number.isSafeInteger(maxAttempts) || maxAttempts < 1) return [];
  const count = Math.min(maxAttempts, providers.length);
  const start = offset % providers.length;
  return Array.from({ length: count }, (_, index) => providers[(start + index) % providers.length]);
}

function extractText(data, protocol) {
  if (protocol === "GEMINI") return (data.candidates?.[0]?.content?.parts || []).map(x => x.text || "").join("\n").trim();
  return String(data.choices?.[0]?.message?.content || data.output_text || data.response || "").trim();
}

export async function callDynamicProvider(provider, apiKey, prompt, allowedHosts = [], attachment = null) {
  const protocol = String(provider.protocol || "").toUpperCase();
  if (!["GEMINI","GROQ","XAI","OPENAI_COMPATIBLE","CUSTOM"].includes(protocol)) throw new Error("PROVIDER_PROTOCOL_UNSUPPORTED");
  const endpoint = validateProviderEndpoint(provider.endpoint_url, protocol, allowedHosts);
  const model = String(provider.model_name || "").trim();
  if (!model || model.length > 160) throw new Error("PROVIDER_MODEL_INVALID");
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort("provider_timeout"), 8000);
  try {
    let url = endpoint.toString();
    let headers = { "content-type": "application/json" };
    let body;
    if (protocol === "GEMINI") {
      url = url.includes("{model}") ? url.replaceAll("{model}", encodeURIComponent(model)) : url;
      if (!url.includes(":generateContent")) url = url.replace(/\/$/, "") + "/models/" + encodeURIComponent(model) + ":generateContent";
      if (apiKey) headers["x-goog-api-key"] = apiKey;
      const parts = [{ text: prompt }];
      if (attachment) parts.push({ inlineData: { mimeType: attachment.mimeType, data: attachment.data } });
      body = JSON.stringify({ contents: [{ role: "user", parts }], generationConfig: { maxOutputTokens: 2048, temperature: 0.3 } });
    } else {
      if (apiKey) headers.authorization = "Bearer " + apiKey;
      if (!/\/chat\/completions(?:\?|$)/.test(url)) url = url.replace(/\/$/, "") + "/chat/completions";
      if (attachment && !String(attachment.mimeType).startsWith("image/")) throw new Error("PROVIDER_ATTACHMENT_UNSUPPORTED");
      const content = attachment ? [
        { type: "text", text: prompt },
        { type: "image_url", image_url: { url: "data:" + attachment.mimeType + ";base64," + attachment.data } }
      ] : prompt;
      body = JSON.stringify({ model, messages: [{ role: "user", content }], temperature: 0.3, max_tokens: 4096 });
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
