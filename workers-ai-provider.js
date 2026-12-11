export async function callWorkersAiProvider(aiBinding, modelName, prompt) {
  if (!aiBinding || typeof aiBinding.run !== "function") throw new Error("CLOUDFLARE_AI_BINDING_MISSING");
  const result = await aiBinding.run(modelName, {
    messages: [
      { role: "system", content: "You are a helpful assistant. Answer clearly and accurately. If uncertain, say so. Do not invent citations or claim live web research." },
      { role: "user", content: String(prompt || "").slice(0, 50000) }
    ],
    max_tokens: 2048,
    temperature: 0.2
  });
  const text = String(result?.response || result?.result?.response || result?.choices?.[0]?.message?.content || "").trim();
  if (!text) throw new Error("CLOUDFLARE_AI_EMPTY_RESPONSE");
  const tokenCount = Number(result?.usage?.total_tokens ?? result?.result?.usage?.total_tokens);
  return { text, tokens: Number.isSafeInteger(tokenCount) && tokenCount >= 0 ? tokenCount : undefined };
}
