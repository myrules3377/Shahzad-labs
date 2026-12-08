import assert from "node:assert/strict";
import { validateProviderEndpoint } from "../dynamic-ai-router.js";

// Only protocols implemented by dynamic-ai-router.js are advertised.
// Cloudflare is supported through its OpenAI-compatible AI Gateway endpoint.
const approved = [
  "generativelanguage.googleapis.com",
  "api.groq.com",
  "api.openai.com",
  "gateway.ai.cloudflare.com"
];

const accepted = [
  ["https://generativelanguage.googleapis.com", "GEMINI"],
  ["https://api.groq.com/openai/v1", "GROQ"],
  ["https://api.openai.com/v1", "OPENAI_COMPATIBLE"],
  ["https://gateway.ai.cloudflare.com/v1/acct/gateway/openai", "CUSTOM"]
];
for (const [url, protocol] of accepted) {
  assert.equal(validateProviderEndpoint(url, protocol, approved).hostname, new URL(url).hostname);
}

const rejected = [
  ["https://attacker.example/v1", "CUSTOM"],
  ["https://api.openai.com.evil.example/v1", "CUSTOM"],
  ["http://api.openai.com/v1", "OPENAI_COMPATIBLE"],
  ["https://127.0.0.1/v1", "CUSTOM"],
  ["https://localhost/v1", "CUSTOM"],
  ["https://api.openai.com./v1", "CUSTOM"],
  ["https://unlisted.vendor.example/v1", "OPENAI_COMPATIBLE"],
  ["https://api.groq.com/v1", "GEMINI"],
  ["https://api.anthropic.com/v1", "CUSTOM"],
  ["https://api.cloudflare.com/client/v4", "CUSTOM"]
];
for (const [url, protocol] of rejected) {
  assert.throws(() => validateProviderEndpoint(url, protocol, approved));
}
assert.throws(() => validateProviderEndpoint("https://attacker.example/v1", "CUSTOM", []));
console.log(JSON.stringify({
  pass: true,
  supportedAdapters: ["GEMINI", "GROQ", "OPENAI_COMPATIBLE", "CLOUDFLARE_OPENAI_COMPATIBLE"],
  approvedVendorHosts: approved.length,
  blockedCases: rejected.length + 1
}));
