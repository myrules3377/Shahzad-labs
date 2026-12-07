const HARD_CAPS = Object.freeze({ MAIN_AI: 30, CHAT_SUMMARIZE: 16, OTHER_TOOLS: 20 });
const CATEGORIES = new Set(Object.keys(HARD_CAPS));
const DAY_KEY = /^\d{4}-\d{2}-\d{2}$/;
const SAFE_ID = /^[A-Za-z0-9._:-]{1,160}$/;

function response(body, status=200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });
}
function validPositiveInt(n, max=1000000000) {
  return Number.isSafeInteger(n) && n >= 0 && n <= max;
}

/**
 * One Durable Object instance is addressed by Pakistan-local day key.
 * All quota mutations for that day are serialized by this single coordinator.
 * D1 remains the durable reporting ledger; this object is the atomic admission gate.
 */
export class QuotaCoordinator {
  constructor(state, env) {
    this.state = state;
    this.env = env;
  }

  async fetch(request) {
    if (request.method !== "POST") return response({ error: "Method not allowed" }, 405);
    let body;
    try { body = await request.json(); } catch { return response({ error: "Invalid JSON" }, 400); }
    if (DAY_KEY.test(String(body.dayKey || ""))) await this.state.storage.setAlarm(Date.now() + 48 * 60 * 60 * 1000);
    const op = body.op;
    if (op === "reserve-user") return this.reserveUser(body);
    if (op === "release-user") return this.releaseUser(body);
    if (op === "reserve-provider") return this.reserveProvider(body);
    if (op === "commit-provider") return this.commitProvider(body);
    if (op === "release-provider") return this.releaseProvider(body);
    if (op === "snapshot") return this.snapshot(body);
    if (op === "next-provider-offset") return this.nextProviderOffset(body);
    return response({ error: "Unsupported quota operation" }, 400);
  }

  validateBase(body) {
    if (!DAY_KEY.test(String(body.dayKey || "")) ||
        !SAFE_ID.test(String(body.userId || "")) ||
        !CATEGORIES.has(body.category)) throw new Error("Invalid quota identity or category");
    if (!validPositiveInt(body.activeUsers, 10000000) || body.activeUsers < 1 ||
        !validPositiveInt(body.totalCapacity, 1000000000)) throw new Error("Invalid capacity inputs");
  }

  async reserveUser(body) {
    try { this.validateBase(body); } catch (e) { return response({ error: e.message }, 400); }
    const { dayKey, userId, category, activeUsers, totalCapacity } = body;
    const requestId = String(body.requestId || "");
    if (!SAFE_ID.test(requestId)) return response({ error: "Invalid request ID" }, 400);
    const hardCap = HARD_CAPS[category];
    const quotaCapEnabled = body.quotaCapEnabled !== false;
    const overrideLimit = Number.isSafeInteger(body.overrideLimit) && body.overrideLimit >= 0 && body.overrideLimit <= hardCap ? body.overrideLimit : 0;
    const equalShare = Math.floor(totalCapacity / activeUsers);
    const effectiveLimit = Math.min(hardCap, quotaCapEnabled ? equalShare : overrideLimit);
    const usageKey = "u:" + dayKey + ":" + userId + ":" + category;
    const reservationKey = "r:" + requestId;

    try {
      const result = await this.state.storage.transaction(async txn => {
        const existing = await txn.get(reservationKey);
        if (existing) return { ok: existing.status === "RESERVED", duplicate: true, usage: existing.usage || 0, limit: effectiveLimit };
        const usage = Number(await txn.get(usageKey) || 0);
        if (usage >= effectiveLimit) return { ok: false, usage, limit: effectiveLimit, reason: "USER_QUOTA_EXHAUSTED" };
        const next = usage + 1;
        await txn.put(usageKey, next);
        await txn.put(reservationKey, { status: "RESERVED", usage: next, usageKey, dayKey, userId, category, createdAt: Date.now() });
        return { ok: true, usage: next, limit: effectiveLimit, equalShare, hardCap, quotaCapBypassed: !quotaCapEnabled };
      });
      return response(result, result.ok ? 200 : 429);
    } catch {
      return response({ error: "Quota reservation failed safely" }, 503);
    }
  }

  async releaseUser(body) {
    const requestId = String(body.requestId || "");
    if (!SAFE_ID.test(requestId)) return response({ error: "Invalid request ID" }, 400);
    try {
      const result = await this.state.storage.transaction(async txn => {
        const key = "r:" + requestId;
        const record = await txn.get(key);
        if (!record || record.status !== "RESERVED") return { released: false };
        const count = Number(await txn.get(record.usageKey) || 0);
        await txn.put(record.usageKey, Math.max(0, count - 1));
        await txn.put(key, { ...record, status: "RELEASED", releasedAt: Date.now() });
        return { released: true };
      });
      return response(result);
    } catch { return response({ error: "Quota release failed safely" }, 503); }
  }

  async alarm() {
    await this.state.storage.deleteAll();
  }

  async expireProviderReservations(txn, now) {
    const lastCleanup = Number(await txn.get("meta:providerCleanupAt") || 0);
    if (now - lastCleanup < 30000) return;
    await txn.put("meta:providerCleanupAt", now);
    const pending = await txn.list({ prefix: "pr:", limit: 100 });
    for (const [key, record] of pending) {
      if (!record || record.status !== "RESERVED" || now - Number(record.createdAt || now) < 60000) continue;
      const usage = await txn.get(record.usageKey) || { requests: 0, tokens: 0, reservedTokens: 0 };
      await txn.put(record.usageKey, {
        ...usage,
        requests: Math.max(0, Number(usage.requests || 0) - 1),
        reservedTokens: Math.max(0, Number(usage.reservedTokens || 0) - Number(record.estimatedTokens || 0))
      });
      await txn.delete(key);
    }
  }

  async reserveProvider(body) {
    const dayKey = String(body.dayKey || ""), providerId = String(body.providerId || "");
    const requestId = String(body.requestId || "");
    const capacity = body.capacity, tokenCapacity = body.tokenCapacity;
    if (!DAY_KEY.test(dayKey) || !SAFE_ID.test(providerId) || !SAFE_ID.test(requestId) ||
        !validPositiveInt(capacity) || !validPositiveInt(tokenCapacity)) return response({ error: "Invalid provider reservation" }, 400);
    const estimatedTokens = body.estimatedTokens === undefined ? 0 : body.estimatedTokens;
    if (!validPositiveInt(estimatedTokens, 10000000)) return response({ error: "Invalid estimated token count" }, 400);
    const usageKey = "p:" + dayKey + ":" + providerId;
    const reservationKey = "pr:" + requestId + ":" + providerId;
    try {
      const result = await this.state.storage.transaction(async txn => {
        await this.expireProviderReservations(txn, Date.now());
        const prior = await txn.get(reservationKey);
        if (prior) return { ok: prior.status === "RESERVED", duplicate: true, requests: prior.requests || 0 };
        const usage = await txn.get(usageKey) || { requests: 0, tokens: 0 };
        const reservedTokens = Number(usage.reservedTokens || 0);
        if (usage.requests >= capacity || (tokenCapacity > 0 && Number(usage.tokens || 0) + reservedTokens + estimatedTokens > tokenCapacity)) {
          return { ok: false, requests: usage.requests, tokens: usage.tokens || 0, reason: "PROVIDER_CAPACITY_EXHAUSTED" };
        }
        const next = { requests: usage.requests + 1, tokens: Number(usage.tokens || 0), reservedTokens: reservedTokens + estimatedTokens };
        await txn.put(usageKey, next);
        await txn.put(reservationKey, { status: "RESERVED", usageKey, requests: next.requests, providerId, dayKey, estimatedTokens, createdAt: Date.now() });
        return { ok: true, requests: next.requests, tokens: next.tokens, reservedTokens: next.reservedTokens };
      });
      return response(result, result.ok ? 200 : 429);
    } catch { return response({ error: "Provider reservation failed safely" }, 503); }
  }

  async commitProvider(body) {
    const requestId = String(body.requestId || ""), providerId = String(body.providerId || "");
    const tokens = body.tokens === undefined ? 0 : body.tokens;
    if (!SAFE_ID.test(requestId) || !SAFE_ID.test(providerId) || !validPositiveInt(tokens, 10000000)) return response({ error: "Invalid provider commit" }, 400);
    try {
      const result = await this.state.storage.transaction(async txn => {
        const key = "pr:" + requestId + ":" + providerId;
        const record = await txn.get(key);
        if (!record || record.status !== "RESERVED") return { committed: false };
        const usage = await txn.get(record.usageKey) || { requests: 0, tokens: 0, reservedTokens: 0 };
        const reserved = Number(record.estimatedTokens || 0);
        const nextTokens = Number(usage.tokens || 0) + tokens;
        await txn.put(record.usageKey, { ...usage, tokens: nextTokens, reservedTokens: Math.max(0, Number(usage.reservedTokens || 0) - reserved) });
        await txn.put(key, { ...record, status: "COMMITTED", actualTokens: tokens, committedAt: Date.now() });
        return { committed: true, tokens: nextTokens };
      });
      return response(result);
    } catch { return response({ error: "Provider commit failed safely" }, 503); }
  }

  async releaseProvider(body) {
    const requestId = String(body.requestId || ""), providerId = String(body.providerId || "");
    if (!SAFE_ID.test(requestId) || !SAFE_ID.test(providerId)) return response({ error: "Invalid provider release" }, 400);
    try {
      const result = await this.state.storage.transaction(async txn => {
        const key = "pr:" + requestId + ":" + providerId;
        const record = await txn.get(key);
        if (!record || record.status !== "RESERVED") return { released: false };
        const usage = await txn.get(record.usageKey) || { requests: 0, tokens: 0 };
        await txn.put(record.usageKey, { ...usage, requests: Math.max(0, usage.requests - 1), reservedTokens: Math.max(0, Number(usage.reservedTokens || 0) - Number(record.estimatedTokens || 0)) });
        await txn.put(key, { ...record, status: "RELEASED", releasedAt: Date.now() });
        return { released: true };
      });
      return response(result);
    } catch { return response({ error: "Provider release failed safely" }, 503); }
  }

  async nextProviderOffset(body) {
    const dayKey = String(body.dayKey || "");
    if (!DAY_KEY.test(dayKey)) return response({ error: "Invalid day key" }, 400);
    try {
      const offset = await this.state.storage.transaction(async txn => {
        const key = "meta:providerRotationOffset";
        const stored = Number(await txn.get(key) || 0);
        const current = Number.isSafeInteger(stored) && stored >= 0 ? stored : 0;
        const next = current < Number.MAX_SAFE_INTEGER ? current + 1 : 0;
        await txn.put(key, next);
        return current;
      });
      return response({ offset });
    } catch { return response({ error: "Provider rotation could not be coordinated safely" }, 503); }
  }

  async snapshot(body) {
    const dayKey = String(body.dayKey || "");
    if (!DAY_KEY.test(dayKey)) return response({ error: "Invalid day key" }, 400);
    const rows = await this.state.storage.list({ prefix: "u:" + dayKey + ":" });
    const usage = {};
    for (const [key, count] of rows) usage[key] = count;
    return response({ dayKey, usage });
  }
}

export { HARD_CAPS };
