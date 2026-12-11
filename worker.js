import { QuotaCoordinator } from "./quota-coordinator.js";
import { callDynamicProvider, validateProviderEndpoint, selectRotatingProviders, validateAiAttachment } from "./dynamic-ai-router.js";
import { searchPublicWeb } from "./public-research.js";
export { QuotaCoordinator };

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
  "Access-Control-Allow-Headers": "Authorization,Content-Type,X-Chat-Id,X-File-Name,X-File-Mime-Type,X-File-Original-Size",
  "Access-Control-Max-Age": "86400"
};
const ISSUER = "shahzad-premium"; // Keep the established issuer so existing sessions remain valid.
const MAX_ATTACHMENT = 35 * 1024 * 1024;
const MAX_AI_ATTACHMENT = 15 * 1024 * 1024;
const MAX_AI_ATTACHMENT_BODY = 21 * 1024 * 1024;
const sockets = new Map();

function json(data, status) {
  return new Response(JSON.stringify(data), { status: status || 200, headers: { ...CORS, "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" } });
}
function fail(message, status) { const e = new Error(message); e.status = status || 400; throw e; }
function failNoLocalFallback(message, status) { const e = new Error(message); e.status = status || 400; e.localFallbackAllowed = false; throw e; }
function b64u(bytes) {
  let s = ""; for (const b of new Uint8Array(bytes)) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g,"-").replace(/\//g,"_").replace(/=+$/,"");
}
function unb64u(s) {
  const raw = atob(String(s).replace(/-/g,"+").replace(/_/g,"/") + "===".slice((String(s).length + 3) % 4));
  return Uint8Array.from(raw, c => c.charCodeAt(0));
}
function utf8(s) { return new TextEncoder().encode(String(s)); }
function fromUtf8(b) { return new TextDecoder().decode(b); }
function randomId() { return crypto.randomUUID(); }
function safeEqual(a,b) {
  const x=utf8(a || ""), y=utf8(b || ""); let d=x.length ^ y.length;
  for(let i=0;i<Math.max(x.length,y.length);i++) d |= (x[i % (x.length || 1)] || 0) ^ (y[i % (y.length || 1)] || 0);
  return d===0;
}
function validId(id) { return /^\d{7}$/.test(String(id || "")); }
function cleanName(s) { return String(s || "encrypted-attachment.bin").replace(/[^A-Za-z0-9._-]/g,"_").slice(0,120) || "encrypted-attachment.bin"; }
function bodyJson(req) { return req.json().catch(() => ({})); }
function bearer(req) { const h=req.headers.get("Authorization") || ""; return h.startsWith("Bearer ") ? h.slice(7) : ""; }

async function hmacKey(secret, usages) {
  return crypto.subtle.importKey("raw", utf8(secret), { name:"HMAC", hash:"SHA-256" }, false, usages);
}
async function signToken(payload, secret) {
  const header=b64u(utf8(JSON.stringify({alg:"HS256",typ:"JWT"})));
  const body=b64u(utf8(JSON.stringify(payload)));
  const input=header+"."+body;
  const sig=await crypto.subtle.sign("HMAC", await hmacKey(secret,["sign"]), utf8(input));
  return input+"."+b64u(sig);
}
async function verifyToken(token, env) {
  if(typeof env.JWT_SECRET!=="string" || env.JWT_SECRET.length<32) fail("JWT_SECRET must contain at least 32 characters.",503);
  const p=String(token || "").split(".");
  if(p.length!==3) fail("Session is invalid or expired. Please sign in again.",401);
  let header,payload;
  try { header=JSON.parse(fromUtf8(unb64u(p[0]))); payload=JSON.parse(fromUtf8(unb64u(p[1]))); } catch { fail("Session is invalid or expired. Please sign in again.",401); }
  if(header.alg!=="HS256" || payload.iss!==ISSUER || !payload.sub || !payload.exp || payload.exp < Math.floor(Date.now()/1000)) fail("Session is invalid or expired. Please sign in again.",401);
  const valid=await crypto.subtle.verify("HMAC",await hmacKey(env.JWT_SECRET,["verify"]),unb64u(p[2]),utf8(p[0]+"."+p[1]));
  if(!valid) fail("Session is invalid or expired. Please sign in again.",401);
  return payload;
}
async function issueToken(user, env) {
  if(typeof env.JWT_SECRET!=="string" || env.JWT_SECRET.length<32) fail("JWT_SECRET must contain at least 32 characters.",503);
  const now=Math.floor(Date.now()/1000);
  return signToken({sub:user.user_id,role:user.role,name:user.display_name,ver:Number(user.session_version || 0),iss:ISSUER,iat:now,exp:now+7*86400},env.JWT_SECRET);
}
async function enforceRateLimit(db, rawKey, limit, windowSeconds) {
  if(!db) fail("Rate-limit database is unavailable.",503);
  const digest=await crypto.subtle.digest("SHA-256",utf8(String(rawKey)));
  const key=b64u(digest), now=Math.floor(Date.now()/1000), windowStart=now-windowSeconds;
  const row=await db.prepare(
    "INSERT INTO api_rate_limits(rate_key,window_start,request_count) VALUES(?,?,1) " +
    "ON CONFLICT(rate_key) DO UPDATE SET " +
    "request_count=CASE WHEN api_rate_limits.window_start<=? THEN 1 ELSE api_rate_limits.request_count+1 END, " +
    "window_start=CASE WHEN api_rate_limits.window_start<=? THEN excluded.window_start ELSE api_rate_limits.window_start END, " +
    "updated_at=CURRENT_TIMESTAMP " +
    "RETURNING request_count"
  ).bind(key,now,windowStart,windowStart).first();
  if(!row || Number(row.request_count)>limit) fail("Too many requests. Please wait before trying again.",429);
}
async function auth(req, env, admin) {
  const token=bearer(req); if(!token) fail("Authentication required.",401);
  const user=await verifyToken(token,env);
  if(admin && user.role!=="ADMIN") fail("Administrator access required.",403);
  const db=env.dp || env.DB;
  if(user.role==="USER") {
    const currentVersion=Number(await setting(db,"password_version:"+user.sub) || 0);
    if(Number(user.ver || 0)!==currentVersion) fail("Password was changed. Please sign in again with your new password.",401);
  }
  // Enforce the current published policy at the API boundary. The status,
  // accept and reject endpoints remain reachable so users can review/respond.
  const path=new URL(req.url).pathname;
  const policyExemptPaths=new Set(["/v1/policy","/v1/policy/status","/v1/policy/accept","/v1/policy/reject"]);
  // Preserve normal 403 Admin authorization responses for non-Admin callers.
  if(user.role!=="ADMIN" && !policyExemptPaths.has(path) && !path.startsWith("/v1/admin/")) {
    let published={},accepted={};
    try { published=JSON.parse((await setting(db,"policy_published")) || "{}"); } catch {}
    try { accepted=JSON.parse((await setting(db,"policy_acceptance:"+user.sub)) || "{}"); } catch {}
    const currentVersion=Number(published.version || 0);
    const pages=Array.isArray(published.pages)?published.pages:[];
    if(currentVersion<1 || pages.length===0 || Number(accepted.version || 0)!==currentVersion) {
      fail("Please review and accept the current Shahzad premium policy before using this service.",428);
    }
  }
  const ip=req.headers.get("CF-Connecting-IP") || "unknown";
  await enforceRateLimit(db,"authenticated:"+user.sub+":"+ip,user.role==="ADMIN"?240:120,60);
  return user;
}
async function hashPassword(password) {
  const salt=crypto.getRandomValues(new Uint8Array(16));
  const material=await crypto.subtle.importKey("raw",utf8(password),"PBKDF2",false,["deriveBits"]);
  const bits=await crypto.subtle.deriveBits({name:"PBKDF2",salt,iterations:100000,hash:"SHA-256"},material,256);
  return "pbkdf2$100000$"+b64u(salt)+"$"+b64u(bits);
}
async function checkPassword(password, encoded) {
  const p=String(encoded || "").split("$");
  if(p.length!==4 || p[0]!=="pbkdf2" || Number(p[1])!==100000) return false;
  const material=await crypto.subtle.importKey("raw",utf8(password),"PBKDF2",false,["deriveBits"]);
  const bits=await crypto.subtle.deriveBits({name:"PBKDF2",salt:unb64u(p[2]),iterations:100000,hash:"SHA-256"},material,256);
  return safeEqual(b64u(bits),p[3]);
}
async function setting(db,key) {
  const r=await db.prepare("SELECT value FROM app_settings WHERE key=?").bind(key).first();
  return r ? r.value : null;
}
async function putSetting(db,key,value) {
  await db.prepare("INSERT INTO app_settings(key,value,updated_at) VALUES(?,?,CURRENT_TIMESTAMP) ON CONFLICT(key) DO UPDATE SET value=excluded.value,updated_at=CURRENT_TIMESTAMP").bind(key,String(value)).run();
}
async function audit(db,userId,type,toolId,query,category) {
  await db.prepare("INSERT INTO audit_events(user_id,event_type,tool_id,query_summary,category) VALUES(?,?,?,?,?)")
    .bind(String(userId),String(type || "activity").slice(0,80),toolId ? String(toolId).slice(0,100) : null,String(query || "").slice(0,500),String(category || "tool").slice(0,80)).run();
}
async function emit(db,userIds,payload) {
  const unique=[...new Set(userIds.map(String))];
  const frame=JSON.stringify(payload);
  for(const id of unique) {
    await db.prepare("INSERT INTO realtime_events(user_id,event_json) VALUES(?,?)").bind(id,frame).run();
    for(const ws of sockets.get(id) || []) { try { ws.send(frame); } catch {} }
  }
}
async function chatMembers(db,chatId) {
  const r=await db.prepare("SELECT user_id FROM chat_members WHERE chat_id=?").bind(chatId).all();
  return (r.results || []).map(x=>x.user_id);
}
async function isMember(db,chatId,userId) {
  return !!(await db.prepare("SELECT 1 AS yes FROM chat_members WHERE chat_id=? AND user_id=?").bind(chatId,userId).first());
}
function b64bytes(s) {
  const raw=atob(s); return Uint8Array.from(raw,c=>c.charCodeAt(0));
}
async function driveKey(env) {
  const raw=String(env.DRIVE_TOKEN_ENCRYPTION_KEY || "");
  let bytes;
  if(/^[0-9a-fA-F]{64}$/.test(raw)) bytes=Uint8Array.from(raw.match(/../g),x=>parseInt(x,16));
  else { try { bytes=b64bytes(raw); } catch { fail("DRIVE_TOKEN_ENCRYPTION_KEY must be a 32-byte hex or base64 key.",500); } }
  if(bytes.length!==32) fail("DRIVE_TOKEN_ENCRYPTION_KEY must decode to exactly 32 bytes.",500);
  return crypto.subtle.importKey("raw",bytes,{name:"AES-GCM"},false,["encrypt","decrypt"]);
}
async function encryptSecret(value,env) {
  const iv=crypto.getRandomValues(new Uint8Array(12));
  const cipher=await crypto.subtle.encrypt({name:"AES-GCM",iv},await driveKey(env),utf8(value));
  return b64u(iv)+"."+b64u(cipher);
}
async function decryptSecret(packed,env) {
  const p=String(packed || "").split(".");
  if(p.length!==2) fail("Stored Google Drive token cannot be read.",500);
  const plain=await crypto.subtle.decrypt({name:"AES-GCM",iv:unb64u(p[0])},await driveKey(env),unb64u(p[1]));
  return fromUtf8(plain);
}
async function providerEncryptionKey(env) {
  const raw=String(env.AI_PROVIDER_ENCRYPTION_KEY || "");
  if(!raw) fail("AI_PROVIDER_ENCRYPTION_KEY is not configured. Add a dedicated 32-byte Worker secret before saving provider keys.",503);
  let bytes;
  if(/^[0-9a-fA-F]{64}$/.test(raw)) bytes=Uint8Array.from(raw.match(/../g),x=>parseInt(x,16));
  else { try { bytes=b64bytes(raw); } catch { fail("AI_PROVIDER_ENCRYPTION_KEY must be a 32-byte hex or base64 key.",503); } }
  if(bytes.length!==32) fail("AI_PROVIDER_ENCRYPTION_KEY must decode to exactly 32 bytes.",503);
  return crypto.subtle.importKey("raw",bytes,{name:"AES-GCM"},false,["encrypt","decrypt"]);
}
async function encryptProviderSecret(value,env) {
  const iv=crypto.getRandomValues(new Uint8Array(12));
  const cipher=await crypto.subtle.encrypt({name:"AES-GCM",iv},await providerEncryptionKey(env),utf8(value));
  return b64u(iv)+"."+b64u(cipher);
}
async function decryptProviderSecret(packed,env) {
  const p=String(packed || "").split(".");
  if(p.length!==2) fail("Stored AI provider key cannot be read.",503);
  const plain=await crypto.subtle.decrypt({name:"AES-GCM",iv:unb64u(p[0])},await providerEncryptionKey(env),unb64u(p[1]));
  return fromUtf8(plain);
}
function googleConfig(env) {
  const clientId=String(env.GOOGLE_CLIENT_ID || "").trim();
  // Accept the conventional uppercase secret name and the legacy mixed-case name.
  const clientSecret=String(env.GOOGLE_CLIENT_SECRET || env.GOOGLE_CLIENT_secret || "").trim();
  const redirect=String(env.GOOGLE_REDIRECT_URI || "https://shahzad-labs-phase2-preview.myrules3377.workers.dev/v1/drive/oauth/callback").trim();
  if(!clientId || !clientSecret || !redirect) fail("Google Drive OAuth credentials are not configured.",503);
  let redirectUrl;
  try { redirectUrl=new URL(redirect); } catch { fail("Preview Google Drive OAuth redirect URL is invalid.",503); }
  if(redirectUrl.origin!=="https://shahzad-labs-phase2-preview.myrules3377.workers.dev" ||
     redirectUrl.pathname!=="/v1/drive/oauth/callback" || redirectUrl.search || redirectUrl.hash) {
    fail("Preview Google Drive OAuth must use the isolated Preview Worker callback URL. Update GOOGLE_REDIRECT_URI in Preview Worker settings.",503);
  }
  return {clientId,clientSecret,redirect};
}
function googleApiFailure(action,response,data) {
  const raw=data && data.error;
  const code=typeof raw==="string" ? raw : String(raw && (raw.status || raw.code) || "");
  const message=String(
    (raw && typeof raw==="object" && raw.message) ||
    data && data.error_description ||
    ""
  ).replace(/[\r\n]+/g," ").replace(/\s+/g," ").trim().slice(0,180);
  const detail=[code,message].filter(Boolean).join(" • ");
  return action+" failed (HTTP "+response.status+")"+(detail ? " • "+detail : "");
}
async function driveAccessToken(db,env) {
  const packed=await setting(db,"drive_refresh_token_enc");
  if(!packed) fail("Google Drive is not connected by the administrator.",503);
  const refresh=await decryptSecret(packed,env);
  const c=googleConfig(env);
  const response=await fetch("https://oauth2.googleapis.com/token",{method:"POST",headers:{"Content-Type":"application/x-www-form-urlencoded"},body:new URLSearchParams({client_id:c.clientId,client_secret:c.clientSecret,refresh_token:refresh,grant_type:"refresh_token"})});
  const data=await response.json().catch(()=>({}));
  if(!response.ok || !data.access_token) fail(googleApiFailure("Google Drive token refresh",response,data)+". Reconnect Drive from Admin.",503);
  return data.access_token;
}
async function driveFolder(db,env,token) {
  let id=await setting(db,"drive_folder_id"); if(id) return id;
  // Prefer the current brand name, but reuse the previous folder to avoid duplicate archives.
  for (const folderName of ["Shahzad premium encrypted","Shahzad Prime encrypted"]) {
    const q=encodeURIComponent("mimeType='application/vnd.google-apps.folder' and name='"+folderName+"' and trashed=false");
    const list=await fetch("https://www.googleapis.com/drive/v3/files?q="+q+"&fields=files(id,name)&pageSize=10",{headers:{Authorization:"Bearer "+token}});
    const data=await list.json().catch(()=>({}));
    if(!list.ok) fail(googleApiFailure("Google Drive folder lookup",list,data),502);
    id=data.files && data.files[0] && data.files[0].id;
    if(id) break;
  }
  if(!id) {
    const create=await fetch("https://www.googleapis.com/drive/v3/files?fields=id",{method:"POST",headers:{Authorization:"Bearer "+token,"Content-Type":"application/json"},body:JSON.stringify({name:"Shahzad premium encrypted",mimeType:"application/vnd.google-apps.folder"})});
    const made=await create.json().catch(()=>({}));
    if(!create.ok || !made.id) fail(googleApiFailure("Google Drive folder creation",create,made),502);
    id=made.id;
  }
  await putSetting(db,"drive_folder_id",id); return id;
}
async function driveWrite(db,env,name,bytes,mime) {
  const token=await driveAccessToken(db,env);
  const folder=await driveFolder(db,env,token);
  const boundary="----ShahzadPremium"+randomId().replace(/-/g,"");
  const meta=utf8("--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"+JSON.stringify({name,parents:[folder],appProperties:{app:"shahzad-prime",encrypted:"true"}})+"\r\n--"+boundary+"\r\nContent-Type: "+(mime || "application/octet-stream")+"\r\n\r\n");
  const tail=utf8("\r\n--"+boundary+"--");
  const data=new Uint8Array(meta.length+bytes.length+tail.length);
  data.set(meta,0); data.set(bytes,meta.length); data.set(tail,meta.length+bytes.length);
  const response=await fetch("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,mimeType,size",{method:"POST",headers:{Authorization:"Bearer "+token,"Content-Type":"multipart/related; boundary="+boundary},body:data});
  const file=await response.json().catch(()=>({}));
  if(!response.ok || !file.id) fail(googleApiFailure("Google Drive file upload",response,file),502);
  return file;
}
async function driveRead(db,env,fileId) {
  const token=await driveAccessToken(db,env);
  const r=await fetch("https://www.googleapis.com/drive/v3/files/"+encodeURIComponent(fileId)+"?alt=media",{headers:{Authorization:"Bearer "+token}});
  if(!r.ok) fail("Google Drive file download failed.",502);
  return new Uint8Array(await r.arrayBuffer());
}
async function driveUpdate(db,env,fileId,bytes) {
  const token=await driveAccessToken(db,env);
  const boundary="----ShahzadPremium"+randomId().replace(/-/g,"");
  const head=utf8("--"+boundary+"\r\nContent-Type: application/octet-stream\r\n\r\n");
  const tail=utf8("\r\n--"+boundary+"--");
  const body=new Uint8Array(head.length+bytes.length+tail.length); body.set(head); body.set(bytes,head.length); body.set(tail,head.length+bytes.length);
  const r=await fetch("https://www.googleapis.com/upload/drive/v3/files/"+encodeURIComponent(fileId)+"?uploadType=multipart",{method:"PATCH",headers:{Authorization:"Bearer "+token,"Content-Type":"multipart/related; boundary="+boundary},body});
  if(!r.ok) fail("Google Drive file update failed.",502);
}
async function driveDelete(db,env,fileId) {
  const token=await driveAccessToken(db,env);
  const r=await fetch("https://www.googleapis.com/drive/v3/files/"+encodeURIComponent(fileId),{method:"DELETE",headers:{Authorization:"Bearer "+token}});
  if(!r.ok && r.status!==404) fail("Google Drive file delete failed.",502);
}
async function envelopeToDrive(db,env,envelope,prefix) {
  if(!envelope || typeof envelope!=="object" || typeof envelope.ciphertext!=="string" || typeof envelope.iv!=="string" || !envelope.wrappedKeys || typeof envelope.wrappedKeys!=="object") fail("Encrypted payload envelope is incomplete.",400);
  const bytes=utf8(JSON.stringify(envelope));
  if(bytes.length>20*1024*1024) fail("Encrypted object is too large.",413);
  const file=await driveWrite(db,env,prefix+"-"+Date.now()+"-"+randomId()+".spenc",bytes,"application/octet-stream");
  return file.id;
}


function karachiDayKey(date = new Date()) {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Karachi", year: "numeric", month: "2-digit", day: "2-digit"
  }).formatToParts(date);
  const values = Object.fromEntries(parts.map(part => [part.type, part.value]));
  return values.year + "-" + values.month + "-" + values.day;
}
function quotaCategoryFor(path, body) {
  if (path === "/v1/ai/summarize") return "CHAT_SUMMARIZE";
  const toolNumber = Number(body.toolNumber || 0);
  if ([3, 43, 79, 91].includes(toolNumber)) return "CHAT_SUMMARIZE";
  if ([5, 75, 76, 85].includes(toolNumber)) return "MAIN_AI";
  if (path === "/v1/ai/tool" || toolNumber > 0) return "OTHER_TOOLS";
  const prompt = String(body.prompt || "").toLowerCase();
  if (/\b(summarize|summary|khulasa|condense|short summary)\b/.test(prompt)) return "CHAT_SUMMARIZE";
  return "MAIN_AI";
}
async function quotaCoordinatorCall(env, dayKey, payload) {
  if (!env.QUOTA_COORDINATOR || typeof env.QUOTA_COORDINATOR.idFromName !== "function") {
    fail("Adaptive quota coordinator is not configured. Admin must complete the Phase 2 Cloudflare binding.", 503);
  }
  const id = env.QUOTA_COORDINATOR.idFromName(dayKey);
  const stub = env.QUOTA_COORDINATOR.get(id);
  const response = await stub.fetch("https://quota-coordinator.internal/", {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(payload)
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) return { ...data, ok: false, status: response.status };
  return data;
}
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

async function adaptiveAiRequest(db, env, user, prompt, category, attachment = null) {
  if (env.ADAPTIVE_QUOTA_ENABLED !== "true") fail("Adaptive AI routing is not enabled.", 503);
  if (!env.QUOTA_COORDINATOR) fail("Adaptive quota coordinator is not configured.", 503);
  const dayKey = karachiDayKey();
  const policy = await db.prepare("SELECT hard_cap AS hardCap,enabled FROM adaptive_feature_policies WHERE feature_class=?").bind(category).first();
  const hardCaps = { MAIN_AI: 30, CHAT_SUMMARIZE: 16, OTHER_TOOLS: 20 };
  const hardCap = Math.min(hardCaps[category] || 0, Number(policy?.hardCap ?? hardCaps[category] ?? 0));
  if (!policy || Number(policy.enabled) !== 1 || hardCap <= 0) fail("This AI category is disabled by Admin.", 403);

  const hostAllowlist = String(env.PROVIDER_HOST_ALLOWLIST || "").split(",").map(x => x.trim().toLowerCase()).filter(Boolean);
  const providerResult = await db.prepare(
    "SELECT p.provider_id AS providerId,p.display_name AS displayName,p.endpoint_url AS endpointUrl,p.model_name AS modelName,p.protocol,p.encrypted_api_key AS encryptedApiKey,p.daily_request_capacity AS requestCapacity,p.daily_token_capacity AS tokenCapacity,p.priority,h.status AS healthStatus,h.consecutive_failures AS failures,h.last_latency_ms AS lastLatencyMs,h.cooldown_until AS cooldownUntil FROM adaptive_provider_registry p LEFT JOIN adaptive_provider_health h ON h.provider_id=p.provider_id WHERE p.enabled=1 AND p.daily_request_capacity>0 AND p.encrypted_api_key IS NOT NULL AND (h.cooldown_until IS NULL OR h.cooldown_until<=CURRENT_TIMESTAMP) ORDER BY p.priority ASC,COALESCE(h.consecutive_failures,0) ASC,COALESCE(h.last_latency_ms,999999) ASC,p.provider_id ASC"
  ).all();
  const providers = (providerResult.results || []).filter(provider => {
    try {
      validateProviderEndpoint(provider.endpointUrl, provider.protocol, hostAllowlist);
      if (attachment && attachment.mimeType === "application/pdf" && provider.protocol !== "GEMINI") return false;
      return true;
    } catch { return false; }
  });
  // A bounded text-only Workers AI fallback keeps the managed Agent usable when
  // no Admin provider has been configured. User-owned providers remain first.
  const workersAiFallback = !attachment && typeof env.AI?.run === "function" ? {
    providerId: "cloudflare-workers-ai",
    displayName: "Cloudflare Workers AI",
    endpointUrl: "cloudflare://workers-ai",
    modelName: "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
    protocol: "CLOUDFLARE_AI",
    encryptedApiKey: null,
    requestCapacity: 100,
    tokenCapacity: 200000,
    priority: Number.MAX_SAFE_INTEGER
  } : null;
  if (!providers.length && !workersAiFallback) fail("No enabled, healthy AI provider is configured in Admin.", 503);

  const totalCapacity = providers.reduce((sum, provider) => sum + Number(provider.requestCapacity || 0), 0)
    + Number(workersAiFallback?.requestCapacity || 0);
  const activeRow = await db.prepare("SELECT COUNT(DISTINCT user_id) AS total FROM adaptive_daily_users WHERE day_key=?").bind(dayKey).first();
  const activeUsers = Math.max(1, Number(activeRow?.total || 0));
  const override = await db.prepare(
    "SELECT quota_cap_enabled AS quotaCapEnabled,main_ai_limit AS mainAiLimit,summarize_limit AS summarizeLimit,other_tools_limit AS otherToolsLimit FROM adaptive_user_overrides WHERE user_id=?"
  ).bind(user.sub).first();
  const quotaCapEnabled = !override || Number(override.quotaCapEnabled) === 1;
  const overrideLimit = category === "MAIN_AI" ? Number(override?.mainAiLimit ?? hardCap)
    : category === "CHAT_SUMMARIZE" ? Number(override?.summarizeLimit ?? hardCap)
    : Number(override?.otherToolsLimit ?? hardCap);

  const requestId = randomId();
  const userReservation = await quotaCoordinatorCall(env, dayKey, {
    op: "reserve-user", dayKey, userId: user.sub, category, activeUsers, totalCapacity,
    quotaCapEnabled, overrideLimit, requestId
  });
  if (!userReservation.ok) {
    if (userReservation.status === 429 || userReservation.reason === "USER_QUOTA_EXHAUSTED") fail("Aaj ki category quota limit complete ho gayi hai.", 429);
    fail("User quota reservation could not be completed safely.", 503);
  }

  if (user.role !== "ADMIN") {
    await db.prepare(
      "INSERT INTO adaptive_user_usage(day_key,user_id,ai_requests,ai_tokens,last_request_at,updated_at) VALUES(?,?,1,0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP) ON CONFLICT(day_key,user_id) DO UPDATE SET ai_requests=ai_requests+1,last_request_at=CURRENT_TIMESTAMP,updated_at=CURRENT_TIMESTAMP"
    ).bind(dayKey, user.sub).run();
  }

  const rotation = await quotaCoordinatorCall(env, dayKey, { op: "next-provider-offset", dayKey });
  if (!Number.isSafeInteger(rotation.offset) || rotation.offset < 0) {
    await quotaCoordinatorCall(env, dayKey, { op: "release-user", requestId });
    fail("Provider rotation could not be coordinated safely.", 503);
  }
  const selectedProviders = selectRotatingProviders(providers, rotation.offset, 3);
  if (workersAiFallback) selectedProviders.push(workersAiFallback);
  const attachmentChars = attachment ? Math.ceil(attachment.data.length * 0.75) : 0;
  const estimatedTokens = Math.min(10000000, Math.ceil((prompt.length + attachmentChars) / 2) + 4096);
  for (const provider of selectedProviders) {
    const isWorkersAiFallback = provider.protocol === "CLOUDFLARE_AI";
    let reserved = false;
    const started = Date.now();
    try {
      const providerReservation = await quotaCoordinatorCall(env, dayKey, {
        op: "reserve-provider", dayKey, providerId: provider.providerId, requestId,
        capacity: Number(provider.requestCapacity), tokenCapacity: Number(provider.tokenCapacity || 0),
        estimatedTokens
      });
      if (!providerReservation.ok) continue;
      reserved = true;
      const apiKey = isWorkersAiFallback ? "" : await decryptProviderSecret(provider.encryptedApiKey, env);
      if (!isWorkersAiFallback && !apiKey) throw new Error("PROVIDER_KEY_NOT_CONFIGURED");
      const providerResponse = isWorkersAiFallback
        ? await callWorkersAiProvider(env.AI, provider.modelName, prompt)
        : await callDynamicProvider({
            endpoint_url: provider.endpointUrl, model_name: provider.modelName, protocol: provider.protocol
          }, apiKey, prompt, hostAllowlist, attachment);
      const answer = String(providerResponse?.text || "").trim();
      if (!answer) throw new Error("PROVIDER_EMPTY_RESPONSE");
      const actualTokens = Number.isSafeInteger(providerResponse?.tokens) && providerResponse.tokens >= 0
        ? providerResponse.tokens : Math.min(10000000, Math.ceil((prompt.length + attachmentChars + answer.length) / 2));
      const committed = await quotaCoordinatorCall(env, dayKey, {
        op: "commit-provider", dayKey, providerId: provider.providerId, requestId, tokens: actualTokens
      });
      if (!committed.committed) throw new Error("PROVIDER_USAGE_COMMIT_FAILED");

      if (!isWorkersAiFallback) {
        await db.prepare(
          "INSERT INTO adaptive_provider_usage(day_key,provider_id,requests,tokens,errors,timeouts,updated_at) VALUES(?,?,1,?,0,0,CURRENT_TIMESTAMP) ON CONFLICT(day_key,provider_id) DO UPDATE SET requests=requests+1,tokens=tokens+excluded.tokens,updated_at=CURRENT_TIMESTAMP"
        ).bind(dayKey, provider.providerId, actualTokens).run();
      }
      if (user.role !== "ADMIN") await db.prepare("UPDATE adaptive_user_usage SET ai_tokens=ai_tokens+?,updated_at=CURRENT_TIMESTAMP WHERE day_key=? AND user_id=?").bind(actualTokens,dayKey,user.sub).run();
      if (!isWorkersAiFallback) {
        await db.prepare(
          "INSERT INTO adaptive_provider_health(provider_id,status,consecutive_failures,last_latency_ms,last_error_code,last_checked_at,cooldown_until,updated_at) VALUES(?,'HEALTHY',0,?,NULL,CURRENT_TIMESTAMP,NULL,CURRENT_TIMESTAMP) ON CONFLICT(provider_id) DO UPDATE SET status='HEALTHY',consecutive_failures=0,last_latency_ms=excluded.last_latency_ms,last_error_code=NULL,last_checked_at=CURRENT_TIMESTAMP,cooldown_until=NULL,updated_at=CURRENT_TIMESTAMP"
        ).bind(provider.providerId, Date.now() - started).run();
      }
      await db.prepare(
        "INSERT INTO adaptive_algorithm_events(event_id,day_key,user_id,mode,decision,reason_code,provider_id,latency_ms) VALUES(?,?,?,?,?,?,?,?)"
      ).bind(randomId(), dayKey, user.sub, category, "ALLOW", "PROVIDER_SUCCESS", provider.providerId, Date.now() - started).run();
      return json({ text: answer, provider: provider.providerId, model: provider.modelName, quota: {
        category, used: userReservation.usage, limit: userReservation.limit, hardCap
      } });
    } catch (error) {
      if (reserved) {
        await quotaCoordinatorCall(env, dayKey, {
          op: "release-provider", dayKey, providerId: provider.providerId, requestId
        }).catch(() => null);
      }
      const latency = Date.now() - started;
      if (!isWorkersAiFallback) {
        await db.prepare(
          "INSERT INTO adaptive_provider_usage(day_key,provider_id,requests,tokens,errors,timeouts,updated_at) VALUES(?,?,0,0,1,?,CURRENT_TIMESTAMP) ON CONFLICT(day_key,provider_id) DO UPDATE SET errors=errors+1,timeouts=timeouts+excluded.timeouts,updated_at=CURRENT_TIMESTAMP"
        ).bind(dayKey, provider.providerId, latency >= 3900 ? 1 : 0).run();
        await db.prepare(
          "INSERT INTO adaptive_provider_health(provider_id,status,consecutive_failures,last_latency_ms,last_error_code,last_checked_at,cooldown_until,updated_at) VALUES(?, 'DEGRADED',1,?,'PROVIDER_ATTEMPT_FAILED',CURRENT_TIMESTAMP,datetime('now','+60 seconds'),CURRENT_TIMESTAMP) ON CONFLICT(provider_id) DO UPDATE SET status=CASE WHEN consecutive_failures+1>=3 THEN 'UNAVAILABLE' ELSE 'DEGRADED' END,consecutive_failures=consecutive_failures+1,last_latency_ms=excluded.last_latency_ms,last_error_code='PROVIDER_ATTEMPT_FAILED',last_checked_at=CURRENT_TIMESTAMP,cooldown_until=datetime('now','+60 seconds'),updated_at=CURRENT_TIMESTAMP"
        ).bind(provider.providerId, latency).run();
      }
    }
  }
  await db.prepare(
    "INSERT INTO adaptive_algorithm_events(event_id,day_key,user_id,mode,decision,reason_code,provider_id,latency_ms) VALUES(?,?,?,?,?,?,NULL,NULL)"
  ).bind(randomId(), dayKey, user.sub, category, "FAILOVER_EXHAUSTED", "NO_PROVIDER_SUCCEEDED").run();
  fail("All eligible AI providers are temporarily unavailable. Your logical request was counted once; provider attempts were tracked separately.", 503);
}

async function handle(req,env) {
  if(req.method==="OPTIONS") return new Response(null,{status:204,headers:CORS});
  const url=new URL(req.url), path=url.pathname, method=req.method, db=env.dp || env.DB;
  if(!db) fail("Cloudflare D1 binding dp is missing (legacy DB fallback is supported).",503);
  if(path==="/health" && method==="GET") {
    const row=await db.prepare("SELECT 1 AS ok").first();
    const adminReplyTable=await db.prepare("SELECT name FROM sqlite_master WHERE type='table' AND name='admin_chat_replies'").first();
    const schemaReady=!!adminReplyTable;
    return json({
      ok:!!row && schemaReady,
      schemaReady,
      schema:{adminChatReplies:schemaReady},
      service:"Shahzad premium hub",
      database:"D1",
      time:new Date().toISOString()
    }, schemaReady ? 200 : 503);
  }
  if(path==="/v1/admin/setup/status" && method==="GET") {
    const email=await setting(db,"admin_email");
    const configured=!!email || !!(await setting(db,"admin_code_hash"));
    const legacyConfigured=!!(await setting(db,"admin_master_hash")) && !configured;
    return json({configured,legacyConfigured,adminEmail:email ? email.replace(/^(.{2}).*(@gmail\.com)$/i,"$1••••$2") : null});
  }
  if(path==="/v1/admin/setup" && method==="POST") {
    const b=await bodyJson(req);
    const email=String(b.email || "").trim().toLowerCase();
    const password=String(b.password || "");
    const code=String(b.adminCode || "");
    if(typeof env.ADMIN_SETUP_TOKEN!=="string" || env.ADMIN_SETUP_TOKEN.length<24 || !safeEqual(b.setupToken,env.ADMIN_SETUP_TOKEN)) fail("One-time setup authorization token is missing or invalid.",403);
    if(!/^[A-Z0-9._%+-]+@gmail\.com$/i.test(email) || email.length>254) fail("Valid Gmail address required.",400);
    if(password.length<10 || password.length>128) fail("Admin account password must be 10–128 characters.",400);
    if(!/^[A-Za-z0-9]{4,12}$/.test(code)) fail("Custom Admin Code must be 4–12 letters or digits.",400);
    const existing=await setting(db,"admin_email");
    const currentCodeHash=await setting(db,"admin_code_hash");
    const legacyHash=await setting(db,"admin_master_hash");
    if(existing || currentCodeHash) fail("Admin registration is permanently locked. Only the existing Admin can unlock.",409);
    const legacyMigration=!!legacyHash;
    if(legacyMigration) {
      if(typeof b.legacyMasterCode!=="string" || !(await checkPassword(b.legacyMasterCode,legacyHash))) fail("Previous Admin Code is required to migrate the existing administrator.",403);
    } else if(await setting(db,"admin_setup_completed_at")) {
      fail("Admin registration is permanently locked.",409);
    }
    // Validate session signing before committing the one-time Admin setup.
    const accessToken=await issueToken({user_id:"admin",role:"ADMIN",display_name:"Administrator"},env);
    const passwordHash=await hashPassword(password), codeHash=await hashPassword(code);
    const lockKey=legacyMigration ? "admin_credentials_migrated" : "admin_setup_completed_at";
    const statements=[
      db.prepare("INSERT INTO app_settings(key,value) VALUES(?,?)").bind(lockKey,new Date().toISOString()),
      db.prepare("INSERT INTO app_settings(key,value) VALUES('admin_email',?)").bind(email),
      db.prepare("INSERT INTO app_settings(key,value) VALUES('admin_password_hash',?)").bind(passwordHash),
      db.prepare("INSERT INTO app_settings(key,value) VALUES('admin_code_hash',?)").bind(codeHash),
      db.prepare("INSERT INTO app_settings(key,value) VALUES('admin_login_failures','0') ON CONFLICT(key) DO UPDATE SET value='0',updated_at=CURRENT_TIMESTAMP")
    ];
    try { await db.batch(statements); }
    catch { fail("Admin registration is already locked or setup could not be committed atomically.",409); }
    return json({accessToken,role:"ADMIN",adminEmail:email},201);
  }
  if(path==="/v1/admin/unlock" && method==="POST") {
    const b=await bodyJson(req), hash=await setting(db,"admin_code_hash") || await setting(db,"admin_master_hash");
    if(!hash) fail("Admin setup has not been completed.",409);
    const lockedUntil=Number(await setting(db,"admin_locked_until") || 0);
    if(lockedUntil>Date.now()) fail("Admin access temporarily locked after repeated failed attempts.",429);
    const ok=typeof b.adminCode==="string" && await checkPassword(b.adminCode,hash);
    if(!ok) {
      await db.prepare("INSERT INTO app_settings(key,value) VALUES('admin_login_failures','1') ON CONFLICT(key) DO UPDATE SET value=CAST(CAST(app_settings.value AS INTEGER)+1 AS TEXT),updated_at=CURRENT_TIMESTAMP").run();
      const attempts=Number(await setting(db,"admin_login_failures") || 0);
      if(attempts>=7) {
        await putSetting(db,"admin_locked_until",String(Date.now()+30*1000));
        await putSetting(db,"admin_login_failures","0");
      }
      fail("Admin Code is incorrect.",401);
    }
    const accessToken=await issueToken({user_id:"admin",role:"ADMIN",display_name:"Administrator"},env);
    await putSetting(db,"admin_login_failures","0");
    await putSetting(db,"admin_locked_until","0");
    return json({accessToken,role:"ADMIN"});
  }
  if(path==="/v1/auth/register" && method==="POST") {
    await enforceRateLimit(db,"register:"+String(req.headers.get("CF-Connecting-IP")||"unknown"),5,600);
    const b=await bodyJson(req), id=String(b.userId || ""), name=String(b.displayName || "").trim(), gender=String(b.gender || "");
    if(validId(id)) await enforceRateLimit(db,"register-account:"+id,3,3600);
    const allowedGenders=new Set(["Male","Female","Other / Non-binary","Prefer not to say"]);
    if(!validId(id) || id==="0000000" || name.length<2 || name.length>80 || !allowedGenders.has(gender) || typeof b.password!=="string" || b.password.length<8 || b.password.length>128 || typeof b.publicKey!=="string" || b.publicKey.length<100 || b.publicKey.length>4096) fail("Valid 7-digit ID, name, gender, password and encryption public key are required.",400);

    // Signup consent is enforced here, not only by the Android UI. The user must
    // accept the exact currently published version before an account is created.
    let publishedPolicy={}; try { publishedPolicy=JSON.parse((await setting(db,"policy_published")) || "{}"); } catch {}
    const policyPages=Array.isArray(publishedPolicy.pages)?publishedPolicy.pages:[];
    const currentPolicyVersion=Number(publishedPolicy.version || 0);
    const requestedPolicyVersion=Number(b.policyVersion);
    if(currentPolicyVersion<1 || policyPages.length===0) fail("The administrator has not published a policy yet.",409);
    if(b.policyConsent!==true) fail("Explicit policy confirmation is required before account creation.",400);
    if(!Number.isInteger(requestedPolicyVersion) || requestedPolicyVersion!==currentPolicyVersion) fail("Policy version changed. Please review the latest policy and submit again.",409);

    // Store the encrypted private-key backup and consent in the same D1 batch
    // as the account row. A partial signup can therefore never strand an account.
    const backup=b.privateKeyBackup;
    if(!backup || typeof backup!=="object" || backup.version!==1 ||
       backup.kdf!=="PBKDF2WithHmacSHA256" || !Number.isInteger(Number(backup.iterations)) ||
       Number(backup.iterations)<100000 || Number(backup.iterations)>1000000 ||
       backup.publicKey!==b.publicKey || typeof backup.salt!=="string" ||
       typeof backup.iv!=="string" || typeof backup.ciphertext!=="string") {
      fail("A valid password-encrypted chat-key backup is required for signup.",400);
    }
    const serializedBackup=JSON.stringify(backup);
    if(serializedBackup.length>20000) fail("Key backup payload is too large.",413);

    // Validate signing configuration and prepare the session before writing
    // any account data, so a bad JWT secret cannot create a locked-out account.
    const accessToken=await issueToken({user_id:id,role:"USER",display_name:name},env);
    const hash=await hashPassword(b.password);
    const acceptedAt=new Date().toISOString();
    try {
      await db.batch([
        db.prepare("INSERT INTO users(user_id,display_name,password_hash,public_key,gender,private_key_backup) VALUES(?,?,?,?,?,?)")
          .bind(id,name,hash,b.publicKey,gender,serializedBackup),
        db.prepare("INSERT INTO app_settings(key,value,updated_at) VALUES(?,?,CURRENT_TIMESTAMP) ON CONFLICT(key) DO UPDATE SET value=excluded.value,updated_at=CURRENT_TIMESTAMP")
          .bind("policy_acceptance:"+id,JSON.stringify({version:currentPolicyVersion,acceptedAt}))
      ]);
    } catch(e) {
      if(String(e.message).includes("UNIQUE") || String(e.message).includes("constraint")) fail("This user ID is already registered on the server.",409);
      throw e;
    }
    return json({accessToken,user:{userId:id,displayName:name,publicKey:b.publicKey,gender}},201);
  }
  if(path==="/v1/auth/login" && method==="POST") {
    await enforceRateLimit(db,"login:"+String(req.headers.get("CF-Connecting-IP")||"unknown"),10,600);
    const b=await bodyJson(req), id=String(b.userId || "");
    if(validId(id)) await enforceRateLimit(db,"login-account:"+id,8,600);
    if(!validId(id) || typeof b.password!=="string") fail("User ID and password are required.",400);
    const user=await db.prepare("SELECT user_id,display_name,password_hash,public_key,private_key_backup,gender FROM users WHERE user_id=?").bind(id).first();
    if(!user || !(await checkPassword(b.password,user.password_hash))) fail("User ID or password is incorrect.",401);
    const sessionVersion=Number(await setting(db,"password_version:"+id) || 0);
    const accessToken=await issueToken({user_id:id,role:user.role || "USER",display_name:user.display_name,session_version:sessionVersion},env);
    await db.prepare("UPDATE users SET last_seen=CURRENT_TIMESTAMP WHERE user_id=?").bind(id).run();
    return json({accessToken,user:{userId:id,displayName:user.display_name,publicKey:user.public_key,gender:user.gender || "Prefer not to say"},privateKeyBackup:user.private_key_backup ? JSON.parse(user.private_key_backup) : null});
  }

  if(path==="/v1/policy" && method==="GET") {
    let published={}; try { published=JSON.parse((await setting(db,"policy_published")) || "{}"); } catch {}
    const pages=Array.isArray(published.pages)?published.pages:[];
    return json({version:Number(published.version || 0),publishedAt:published.publishedAt || null,pages});
  }
  const ensureWallpaperTable = async () => {
    await db.prepare("CREATE TABLE IF NOT EXISTS vip_wallpapers (wallpaper_id TEXT PRIMARY KEY,title TEXT NOT NULL,mime_type TEXT NOT NULL,image BLOB NOT NULL,created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)").run();
  };
  if(path==="/v1/wallpapers" && method==="GET") {
    await ensureWallpaperTable();
    const rows=await db.prepare("SELECT wallpaper_id AS id,title,mime_type AS mimeType,created_at AS createdAt FROM vip_wallpapers ORDER BY created_at DESC").all();
    return json({wallpapers:rows.results || [],defaultWallpaperId:await setting(db,"vip_wallpaper_default_id") || ""});
  }
  const publicWallpaperMatch=path.match(/^\/v1\/wallpapers\/(shared_[A-Za-z0-9_-]+)$/);
  if(publicWallpaperMatch && method==="GET") {
    await ensureWallpaperTable();
    const row=await db.prepare("SELECT mime_type AS mimeType,image FROM vip_wallpapers WHERE wallpaper_id=?").bind(publicWallpaperMatch[1]).first();
    if(!row) fail("Wallpaper not found.",404);
    return new Response(row.image,{status:200,headers:{...CORS,"Content-Type":row.mimeType,"Cache-Control":"public, max-age=3600","X-Content-Type-Options":"nosniff"}});
  }

  const noAuthRoutes=["/v1/admin/drive/connect"];
  const user=await auth(req,env,false);
  if(user.role==="ADMIN" && user.sub!=="admin") fail("Legacy admin session is no longer accepted. Unlock again.",401);
  if(path==="/v1/security/audit/membership-leaves" && method==="POST") {
    if(user.role!=="ADMIN" || user.sub!=="admin") fail("Restricted security audit access requires the system Admin role.",403);
    const b=await bodyJson(req);
    const scope=String(b.scope || ""), resourceId=String(b.resourceId || ""), purpose=String(b.purpose || ""), requestId=String(b.requestId || "");
    if(!["CHANNEL","GROUP"].includes(scope) || !/^[A-Za-z0-9_-]{8,100}$/.test(resourceId) || !["abuse_investigation","membership_dispute","security_incident"].includes(purpose) || !/^[A-Za-z0-9_-]{12,80}$/.test(requestId)) fail("A valid scope, resource, approved purpose and request ID are required.",400);
    const rows=await db.prepare("SELECT user_ref AS userId,event_type AS eventType,occurred_at AS occurredAt,expires_at AS expiresAt FROM membership_leave_audit WHERE scope=? AND resource_id=? AND expires_at>CURRENT_TIMESTAMP ORDER BY occurred_at DESC LIMIT 100").bind(scope,resourceId).all();
    await db.prepare("INSERT INTO security_audit_access(access_id,actor_id,purpose,resource_scope,resource_id,request_id) VALUES(?,?,?,?,?,?)").bind(randomId(),user.sub,purpose,scope,resourceId,requestId).run();
    await audit(db,user.sub,"restricted_security_audit_access",resourceId,"Accessed minimal 90-day membership leave audit records for "+purpose,"security-audit");
    return json({records:rows.results || [],count:(rows.results || []).length,accessLogged:true});
  }
  if(path==="/v1/preview/e2e/cleanup" && method==="POST") {
    if(env.PREVIEW_E2E_CLEANUP_ENABLED!=="true") fail("Preview E2E cleanup is disabled.",404);
    const b=await bodyJson(req), targetId=String(b.userId || "");
    if(targetId!==user.sub) fail("A test account may only clean up its own account.",403);
    const profile=await db.prepare("SELECT display_name AS displayName FROM users WHERE user_id=?").bind(user.sub).first();
    if(profile?.displayName!=="Preview Disposable E2E") fail("Only explicitly marked disposable Preview E2E accounts can be removed.",403);

    // Remove only resources created by this explicitly disposable Preview account.
    // This keeps multi-user governance E2E runs self-cleaning without touching
    // unrelated Preview users, groups, channels, or production data.
    const groups=await db.prepare("SELECT c.chat_id AS chatId FROM chats c JOIN chat_metadata m ON m.chat_id=c.chat_id WHERE c.created_by=? AND m.chat_type='GROUP'").bind(user.sub).all();
    const channels=await db.prepare("SELECT channel_id AS channelId FROM channels WHERE owner_id=?").bind(user.sub).all();
    const statements=[];
    for(const row of (groups.results||[])) {
      const id=row.chatId;
      statements.push(
        db.prepare("DELETE FROM message_user_states WHERE message_id IN (SELECT message_id FROM messages WHERE chat_id=?)").bind(id),
        db.prepare("DELETE FROM message_reactions WHERE message_id IN (SELECT message_id FROM messages WHERE chat_id=?)").bind(id),
        db.prepare("DELETE FROM attachments WHERE chat_id=?").bind(id),
        db.prepare("DELETE FROM messages WHERE chat_id=?").bind(id),
        db.prepare("DELETE FROM group_photos WHERE chat_id=?").bind(id),
        db.prepare("DELETE FROM group_invite_links WHERE chat_id=?").bind(id),
        db.prepare("DELETE FROM group_admins WHERE chat_id=?").bind(id),
        db.prepare("DELETE FROM chat_members WHERE chat_id=?").bind(id),
        db.prepare("DELETE FROM chat_user_settings WHERE chat_id=?").bind(id),
        db.prepare("DELETE FROM chat_presence WHERE chat_id=?").bind(id),
        db.prepare("DELETE FROM chat_reports WHERE chat_id=?").bind(id),
        db.prepare("DELETE FROM chat_metadata WHERE chat_id=?").bind(id),
        db.prepare("DELETE FROM chats WHERE chat_id=? AND created_by=?").bind(id,user.sub)
      );
    }
    for(const row of (channels.results||[])) {
      const id=row.channelId;
      statements.push(
        db.prepare("DELETE FROM channel_posts WHERE channel_id=?").bind(id),
        db.prepare("DELETE FROM channel_leadership WHERE channel_id=?").bind(id),
        db.prepare("DELETE FROM channel_settings WHERE channel_id=?").bind(id),
        db.prepare("DELETE FROM channel_members WHERE channel_id=?").bind(id),
        db.prepare("DELETE FROM channels WHERE channel_id=? AND owner_id=?").bind(id,user.sub)
      );
    }
    statements.push(
      db.prepare("DELETE FROM chat_sync_jobs WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM membership_leave_audit WHERE user_ref=?").bind(user.sub),
      db.prepare("DELETE FROM adaptive_daily_users WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM adaptive_user_usage WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM adaptive_user_overrides WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM adaptive_algorithm_events WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM audit_events WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM security_audit_access WHERE actor_id=?").bind(user.sub),
      db.prepare("DELETE FROM realtime_events WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM feedback WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM push_devices WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM statuses WHERE owner_id=?").bind(user.sub),
      db.prepare("DELETE FROM user_security_settings WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM user_restrictions WHERE user_id=?").bind(user.sub),
      db.prepare("DELETE FROM user_contacts WHERE owner_id=? OR contact_id=?").bind(user.sub,user.sub),
      db.prepare("DELETE FROM blocked_users WHERE blocker_id=? OR blocked_user_id=?").bind(user.sub,user.sub),
      db.prepare("DELETE FROM app_settings WHERE key=?").bind("self_awareness_profile:"+user.sub),
      db.prepare("DELETE FROM app_settings WHERE key=? OR key=?").bind("policy_acceptance:"+user.sub,"policy_rejection:"+user.sub),
      db.prepare("DELETE FROM users WHERE user_id=? AND display_name='Preview Disposable E2E'").bind(user.sub)
    );
    // Only after the final disposable test account is removed, reset the
    // CI runner's own IP counters so repeated Preview E2E runs do not inherit
    // stale registration/login limits. This route is disabled outside Preview.
    const remainingTestAccounts=await db.prepare("SELECT COUNT(*) AS total FROM users WHERE display_name='Preview Disposable E2E' AND user_id<>?").bind(user.sub).first();
    if(Number(remainingTestAccounts?.total || 0)===0) {
      const ip=req.headers.get("CF-Connecting-IP") || "unknown";
      for(const key of ["register:"+ip,"login:"+ip]) {
        const digest=await crypto.subtle.digest("SHA-256",utf8(key));
        statements.push(db.prepare("DELETE FROM api_rate_limits WHERE rate_key=?").bind(b64u(digest)));
      }
    }
    await db.batch(statements);
    return json({cleaned:true,accountRemoved:true,groupsRemoved:(groups.results||[]).length,channelsRemoved:(channels.results||[]).length});
  }
  if(env.ADAPTIVE_QUOTA_ENABLED==="true" && user.role!=="ADMIN") {
    const dayKey=karachiDayKey();
    await db.prepare("INSERT INTO adaptive_daily_users(day_key,user_id,display_name_snapshot,first_seen_at,last_seen_at) VALUES(?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP) ON CONFLICT(day_key,user_id) DO UPDATE SET display_name_snapshot=excluded.display_name_snapshot,last_seen_at=CURRENT_TIMESTAMP").bind(dayKey,user.sub,String(user.name || "").slice(0,120)).run();
  }
  const adminOnly=()=>{ if(user.role!=="ADMIN" || user.sub!=="admin") fail("Administrator access required.",403); };

  if(path==="/v1/policy/status" && method==="GET") {
    let published={},accepted={},rejection={};
    try { published=JSON.parse((await setting(db,"policy_published")) || "{}"); } catch {}
    try { accepted=JSON.parse((await setting(db,"policy_acceptance:"+user.sub)) || "{}"); } catch {}
    try { rejection=JSON.parse((await setting(db,"policy_rejection:"+user.sub)) || "{}"); } catch {}
    const pages=Array.isArray(published.pages)?published.pages:[];
    const version=Number(published.version || 0), acceptedVersion=Number(accepted.version || 0), rejectedVersion=Number(rejection.version || 0);
    const hasPublishedPolicy=version>0 && pages.length>0;
    return json({version,acceptedVersion,rejectedVersion,rejected:rejectedVersion===version && version>0,hasPublishedPolicy,requiresAcceptance:!hasPublishedPolicy || acceptedVersion!==version});
  }

  if(path==="/v1/admin/ai/providers" && method==="GET") {
    adminOnly();
    const gemini=await getAiProviderKey("gemini"), groq=await getAiProviderKey("groq");
    const orderRaw=await setting(db,"ai_provider_order");
    let order=["gemini","groq","cloudflare"];
    try { const parsed=JSON.parse(orderRaw || "[]"); if(Array.isArray(parsed) && parsed.length===3 && new Set(parsed).size===3 && parsed.every(x=>["gemini","groq","cloudflare"].includes(x))) order=parsed; } catch {}
    return json({
      providers:{
        gemini:{configured:!!gemini,model:await setting(db,"ai_model_gemini") || "gemini-3.5-flash-lite"},
        groq:{configured:!!groq,model:await setting(db,"ai_model_groq") || "openai/gpt-oss-120b"},
        cloudflare:{configured:typeof env.AI?.run==="function",model:await setting(db,"ai_model_cloudflare") || "@cf/meta/llama-3.3-70b-instruct-fp8-fast"}
      },
      order,
      keyStorage:"AES-GCM encrypted in D1 using the Worker-only DRIVE_TOKEN_ENCRYPTION_KEY. Keys are never returned."
    });
  }
  if(path==="/v1/admin/ai/providers" && method==="POST") {
    adminOnly();
    const b=await bodyJson(req);
    for(const provider of ["gemini","groq"]) {
      const keyName=provider+"ApiKey", clearName="clear"+provider.charAt(0).toUpperCase()+provider.slice(1);
      const key=typeof b[keyName]==="string" ? b[keyName].trim() : "";
      if(key.length>0) {
        if(key.length<12 || key.length>512 || /\s/.test(key)) fail(provider+" API key format is invalid.",400);
        await putSetting(db,"ai_key_"+provider+"_enc",await encryptSecret(key,env));
      } else if(b[clearName]===true) {
        await db.prepare("DELETE FROM app_settings WHERE key=?").bind("ai_key_"+provider+"_enc").run();
      }
    }
    for(const provider of ["gemini","groq","cloudflare"]) {
      const model=typeof b[provider+"Model"]==="string" ? b[provider+"Model"].trim() : "";
      if(model) {
        if(model.length>128 || !/^[A-Za-z0-9@._:/-]+$/.test(model)) fail(provider+" model ID is invalid.",400);
        await putSetting(db,"ai_model_"+provider,model);
      }
    }
    if(Array.isArray(b.order)) {
      const order=b.order.map(x=>String(x));
      if(order.length!==3 || new Set(order).size!==3 || order.some(x=>!["gemini","groq","cloudflare"].includes(x))) fail("Provider order must contain Gemini, Groq and Cloudflare exactly once.",400);
      await putSetting(db,"ai_provider_order",JSON.stringify(order));
    }
    await audit(db,user.sub,"admin_ai_providers_updated",null,"Updated AI provider configuration without returning secrets","admin-ai");
    return json({saved:true});
  }
  if(path==="/v1/admin/ai/provider-registry" && method==="GET") {
    adminOnly();
    const rows=await db.prepare("SELECT p.provider_id AS providerId,p.display_name AS displayName,p.endpoint_url AS endpointUrl,p.model_name AS modelName,p.protocol,p.daily_request_capacity AS dailyRequestCapacity,p.daily_token_capacity AS dailyTokenCapacity,p.priority,p.enabled,CASE WHEN p.encrypted_api_key IS NULL THEN 0 ELSE 1 END AS keyConfigured,COALESCE(h.status,'UNKNOWN') AS healthStatus,COALESCE(h.consecutive_failures,0) AS consecutiveFailures,h.last_latency_ms AS lastLatencyMs,h.last_error_code AS lastErrorCode,h.last_checked_at AS lastCheckedAt,h.cooldown_until AS cooldownUntil,p.created_at AS createdAt,p.updated_at AS updatedAt FROM adaptive_provider_registry p LEFT JOIN adaptive_provider_health h ON h.provider_id=p.provider_id ORDER BY p.priority ASC,p.provider_id ASC").all();
    return json({providers:rows.results || []});
  }
  if(path==="/v1/admin/ai/provider-registry" && method==="POST") {
    adminOnly();
    const b=await bodyJson(req);
    const providerId=String(b.providerId || "").trim().toLowerCase();
    const displayName=String(b.displayName || "").trim().slice(0,80);
    const endpointUrl=String(b.endpointUrl || "").trim();
    const modelName=String(b.modelName || "").trim();
    const protocol=String(b.protocol || "").toUpperCase();
    const requestCapacity=Number(b.dailyRequestCapacity);
    const tokenCapacity=Number(b.dailyTokenCapacity || 0);
    const priority=Number(b.priority === undefined ? 100 : b.priority);
    if(!/^[a-z0-9][a-z0-9_-]{1,63}$/.test(providerId) || !displayName || !modelName || modelName.length>160 || !/^[A-Za-z0-9@._:/-]+$/.test(modelName)) fail("Provider ID, display name or model is invalid.",400);
    if(!["GEMINI","GROQ","OPENAI_COMPATIBLE","CUSTOM"].includes(protocol)) fail("Unsupported provider protocol.",400);
    if(!Number.isSafeInteger(requestCapacity) || requestCapacity<1 || requestCapacity>1000000 ||
       !Number.isSafeInteger(tokenCapacity) || tokenCapacity<0 || tokenCapacity>1000000000 ||
       !Number.isSafeInteger(priority) || priority<0 || priority>100000) fail("Provider capacity or priority is invalid.",400);
    const allowlist=String(env.PROVIDER_HOST_ALLOWLIST || "").split(",").map(x=>x.trim().toLowerCase()).filter(Boolean);
    try { validateProviderEndpoint(endpointUrl,protocol,allowlist); } catch { fail("Provider endpoint blocked. Use HTTPS and an approved public provider hostname.",400); }
    const prior=await db.prepare("SELECT encrypted_api_key AS encryptedApiKey FROM adaptive_provider_registry WHERE provider_id=?").bind(providerId).first();
    let encryptedKey=prior?.encryptedApiKey || null;
    const apiKey=typeof b.apiKey==="string" ? b.apiKey.trim() : "";
    if(apiKey) {
      if(apiKey.length<12 || apiKey.length>512 || /\s/.test(apiKey)) fail("Provider API key format is invalid.",400);
      encryptedKey=await encryptProviderSecret(apiKey,env);
    } else if(b.clearApiKey===true) encryptedKey=null;
    const enabled=b.enabled===true;
    if(enabled && !encryptedKey) fail("Provider API key is required before enabling this provider.",400);
    await db.prepare("INSERT INTO adaptive_provider_registry(provider_id,display_name,endpoint_url,model_name,protocol,encrypted_api_key,daily_request_capacity,daily_token_capacity,priority,enabled,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP) ON CONFLICT(provider_id) DO UPDATE SET display_name=excluded.display_name,endpoint_url=excluded.endpoint_url,model_name=excluded.model_name,protocol=excluded.protocol,encrypted_api_key=excluded.encrypted_api_key,daily_request_capacity=excluded.daily_request_capacity,daily_token_capacity=excluded.daily_token_capacity,priority=excluded.priority,enabled=excluded.enabled,updated_at=CURRENT_TIMESTAMP")
      .bind(providerId,displayName,endpointUrl,modelName,protocol,encryptedKey,requestCapacity,tokenCapacity,priority,enabled?1:0).run();
    await audit(db,user.sub,"admin_provider_registry_saved",providerId,"Saved provider metadata; secret value was encrypted and not logged","admin-ai");
    return json({saved:true,providerId,keyConfigured:true});
  }
  const providerTestMatch=path.match(/^\/v1\/admin\/ai\/provider-registry\/([a-z0-9][a-z0-9_-]{1,63})\/test$/);
  if(providerTestMatch && method==="POST") {
    adminOnly();
    const provider=await db.prepare("SELECT provider_id AS providerId,endpoint_url AS endpoint_url,model_name AS model_name,protocol,encrypted_api_key AS encryptedApiKey FROM adaptive_provider_registry WHERE provider_id=?").bind(providerTestMatch[1]).first();
    if(!provider) fail("Provider not found.",404);
    if(!provider.encryptedApiKey) fail("Provider API key is not configured.",409);
    const allowlist=String(env.PROVIDER_HOST_ALLOWLIST || "").split(",").map(x=>x.trim().toLowerCase()).filter(Boolean);
    const started=Date.now();
    try {
      validateProviderEndpoint(provider.endpoint_url,provider.protocol,allowlist);
      const apiKey=await decryptProviderSecret(provider.encryptedApiKey,env);
      await callDynamicProvider(provider,apiKey,"Reply with exactly: OK",allowlist,null);
      const latency=Math.max(0,Date.now()-started);
      await db.prepare("INSERT INTO adaptive_provider_health(provider_id,status,consecutive_failures,last_latency_ms,last_error_code,last_checked_at,cooldown_until,updated_at) VALUES(?,'HEALTHY',0,?,NULL,CURRENT_TIMESTAMP,NULL,CURRENT_TIMESTAMP) ON CONFLICT(provider_id) DO UPDATE SET status='HEALTHY',consecutive_failures=0,last_latency_ms=excluded.last_latency_ms,last_error_code=NULL,last_checked_at=CURRENT_TIMESTAMP,cooldown_until=NULL,updated_at=CURRENT_TIMESTAMP").bind(provider.providerId,latency).run();
      await audit(db,user.sub,"admin_provider_connectivity_test",provider.providerId,"Provider connectivity test succeeded; secret value was not returned or logged","admin-ai");
      return json({tested:true,providerId:provider.providerId,status:"HEALTHY",latencyMs:latency,model:provider.model_name});
    } catch(e) {
      const latency=Math.max(0,Date.now()-started);
      const rawCode=String(e?.message || "PROVIDER_TEST_FAILED");
      const safeCode=/^PROVIDER_[A-Z0-9_]+$/.test(rawCode) ? rawCode : "PROVIDER_TEST_FAILED";
      await db.prepare("INSERT INTO adaptive_provider_health(provider_id,status,consecutive_failures,last_latency_ms,last_error_code,last_checked_at,cooldown_until,updated_at) VALUES(?,'UNAVAILABLE',1,?,?,CURRENT_TIMESTAMP,NULL,CURRENT_TIMESTAMP) ON CONFLICT(provider_id) DO UPDATE SET status='UNAVAILABLE',consecutive_failures=adaptive_provider_health.consecutive_failures+1,last_latency_ms=excluded.last_latency_ms,last_error_code=excluded.last_error_code,last_checked_at=CURRENT_TIMESTAMP,updated_at=CURRENT_TIMESTAMP").bind(provider.providerId,latency,safeCode).run();
      await audit(db,user.sub,"admin_provider_connectivity_test_failed",provider.providerId,"Provider connectivity test failed with a sanitized error code; secret value was not returned or logged","admin-ai");
      return json({tested:true,providerId:provider.providerId,status:"UNAVAILABLE",latencyMs:latency,errorCode:safeCode},502);
    }
  }
  const providerDeleteMatch=path.match(/^\/v1\/admin\/ai\/provider-registry\/([a-z0-9][a-z0-9_-]{1,63})$/);
  if(providerDeleteMatch && method==="DELETE") {
    adminOnly();
    const providerId=providerDeleteMatch[1];
    await db.prepare("DELETE FROM adaptive_provider_health WHERE provider_id=?").bind(providerId).run();
    const result=await db.prepare("DELETE FROM adaptive_provider_registry WHERE provider_id=?").bind(providerId).run();
    if(!result.meta || result.meta.changes<1) fail("Provider not found.",404);
    await audit(db,user.sub,"admin_provider_registry_deleted",providerId,"Deleted provider registry entry and health record","admin-ai");
    return json({deleted:true,providerId});
  }
  if(path==="/v1/admin/ai/quota-policy" && method==="GET") {
    adminOnly();
    const policies=await db.prepare("SELECT feature_class AS category,hard_cap AS hardCap,enabled FROM adaptive_feature_policies ORDER BY feature_class").all();
    const overrides=await db.prepare("SELECT user_id AS userId,quota_cap_enabled AS quotaCapEnabled,main_ai_limit AS mainAiLimit,summarize_limit AS summarizeLimit,other_tools_limit AS otherToolsLimit,reason,updated_by AS updatedBy,updated_at AS updatedAt FROM adaptive_user_overrides ORDER BY updated_at DESC").all();
    return json({policies:policies.results || [],overrides:overrides.results || [],hardCeilings:{MAIN_AI:30,CHAT_SUMMARIZE:16,OTHER_TOOLS:20}});
  }
  if(path==="/v1/admin/ai/quota-policy" && method==="PATCH") {
    adminOnly();
    const b=await bodyJson(req);
    const target=String(b.userId || "");
    if(!validId(target)) fail("Valid 7-digit user ID required.",400);
    if(!(await db.prepare("SELECT 1 AS yes FROM users WHERE user_id=?").bind(target).first())) fail("User not found.",404);
    if(typeof b.quotaCapEnabled!=="boolean") fail("quotaCapEnabled must be true or false.",400);
    const main=Number(b.mainAiLimit ?? 30), summary=Number(b.summarizeLimit ?? 16), other=Number(b.otherToolsLimit ?? 20);
    if(!Number.isInteger(main)||main<0||main>30||!Number.isInteger(summary)||summary<0||summary>16||!Number.isInteger(other)||other<0||other>20) fail("Override limits cannot exceed the category hard ceilings.",400);
    const reason=String(b.reason || "").trim().slice(0,500);
    await db.prepare("INSERT INTO adaptive_user_overrides(user_id,quota_cap_enabled,main_ai_limit,summarize_limit,other_tools_limit,reason,updated_by,updated_at) VALUES(?,?,?,?,?,?,?,CURRENT_TIMESTAMP) ON CONFLICT(user_id) DO UPDATE SET quota_cap_enabled=excluded.quota_cap_enabled,main_ai_limit=excluded.main_ai_limit,summarize_limit=excluded.summarize_limit,other_tools_limit=excluded.other_tools_limit,reason=excluded.reason,updated_by=excluded.updated_by,updated_at=CURRENT_TIMESTAMP")
      .bind(target,b.quotaCapEnabled?1:0,main,summary,other,reason,user.sub).run();
    await audit(db,user.sub,"admin_user_quota_override",target,"Updated bounded per-user quota policy","admin-ai");
    return json({saved:true,userId:target,quotaCapEnabled:b.quotaCapEnabled,mainAiLimit:main,summarizeLimit:summary,otherToolsLimit:other});
  }

  if((path==="/v1/ai/chat" || path==="/v1/ai/tool" || path==="/v1/ai/summarize" || path==="/v1/ai/attachment") && method==="POST") {
    if(path==="/v1/ai/chat" && (await setting(db,"user_messages_enabled:"+user.sub))==="false") {
      fail("Messaging has been disabled for this account by Admin. Contact support if you think this is a mistake.",403);
    }
    const aiFeature=await setting(db,"feature_enabled_chat_ai_tools");
    if(aiFeature!=="true") failNoLocalFallback("AI tools are currently disabled by the administrator.",403);
    let b, attachment=null;
    if(path==="/v1/ai/attachment") {
      const declaredLength=Number(req.headers.get("Content-Length") || 0);
      if(declaredLength>MAX_AI_ATTACHMENT_BODY) fail("AI attachment request is too large.",413);
      const raw=await req.text();
      if(utf8(raw).length>MAX_AI_ATTACHMENT_BODY) fail("AI attachment request is too large.",413);
      try { b=JSON.parse(raw); } catch { fail("Invalid AI attachment request.",400); }
    } else { b=await bodyJson(req); }
    if(!b || typeof b!=="object" || Array.isArray(b)) fail("Invalid AI request body.",400);
    const prompt=String(b.prompt || "").trim();
    if(!prompt || prompt.length>20000) fail("AI prompt must contain 1–20,000 characters.",400);
    const requestedTool=Number(b.toolNumber || 0);
    const toolRouteRequiresAuthorization=path==="/v1/ai/tool" || path==="/v1/ai/summarize" ||
      path==="/v1/ai/attachment" || requestedTool>0;
    if(toolRouteRequiresAuthorization) {
      if(!Number.isInteger(requestedTool) || requestedTool<1 || requestedTool>104) fail("A valid enabled tool number is required for this AI route.",400);
      if(path==="/v1/ai/summarize" && ![3,43,79,91].includes(requestedTool)) fail("This tool is not authorized for the summarize endpoint.",400);
      await requireToolEnabled(requestedTool);
    }
    // Check tool permission before decoding or validating a potentially large attachment.
    if(path==="/v1/ai/attachment") {
      try { attachment=validateAiAttachment(b.mimeType,b.data,MAX_AI_ATTACHMENT); }
      catch(error) {
        const code=String(error?.message || "");
        if(code==="AI_ATTACHMENT_MIME_UNSUPPORTED") fail("Supported AI attachments are JPEG, PNG, WebP, GIF or PDF.",415);
        if(code==="AI_ATTACHMENT_TOO_LARGE") fail("AI attachment must be between 1 byte and 15 MB.",413);
        fail("AI attachment data or file signature is invalid.",400);
      }
    }
    if(env.ADAPTIVE_QUOTA_ENABLED==="true") return await adaptiveAiRequest(db,env,user,prompt,quotaCategoryFor(path,b),attachment);
    if(attachment) fail("Quota-routed attachment AI is not enabled yet.",503);
    let order=["gemini","groq","cloudflare"];
    try {
      const parsed=JSON.parse((await setting(db,"ai_provider_order")) || "[]");
      if(Array.isArray(parsed) && parsed.length===3 && new Set(parsed).size===3 && parsed.every(x=>["gemini","groq","cloudflare"].includes(x))) order=parsed;
    } catch {}
    const failures=[];
    for(const provider of order) {
      const model=await setting(db,"ai_model_"+provider) || (provider==="gemini" ? "gemini-3.5-flash-lite" : provider==="groq" ? "openai/gpt-oss-120b" : "@cf/meta/llama-3.3-70b-instruct-fp8-fast");
      let key="";
      if(provider==="gemini" || provider==="groq") {
        try { key=await getAiProviderKey(provider); }
        catch { failures.push(provider+"_key_unavailable"); continue; }
      }
      if(provider==="gemini" && !key) { failures.push("gemini_not_configured"); continue; }
      if(provider==="groq" && !key) { failures.push("groq_not_configured"); continue; }
      if(provider==="cloudflare" && typeof env.AI?.run!=="function") { failures.push("cloudflare_ai_binding_missing"); continue; }
      for(let attempt=0;attempt<2;attempt++) {
        try {
          let answer="";
          if(provider==="gemini") {
            const response=await fetch("https://generativelanguage.googleapis.com/v1beta/models/"+encodeURIComponent(model)+":generateContent",{
              method:"POST",headers:{"Content-Type":"application/json","x-goog-api-key":key},
              body:JSON.stringify({contents:[{role:"user",parts:[{text:prompt}]}]}),
              signal:AbortSignal.timeout(12000)
            });
            const data=await response.json().catch(()=>({}));
            if(!response.ok) throw Object.assign(new Error("Gemini provider request failed"),{status:response.status});
            answer=(data.candidates?.[0]?.content?.parts || []).map(p=>p.text || "").join("\n").trim();
          } else if(provider==="groq") {
            const response=await fetch("https://api.groq.com/openai/v1/chat/completions",{
              method:"POST",headers:{"Content-Type":"application/json","Authorization":"Bearer "+key},
              body:JSON.stringify({model,messages:[{role:"user",content:prompt}],temperature:0.3,max_tokens:4096}),
              signal:AbortSignal.timeout(12000)
            });
            const data=await response.json().catch(()=>({}));
            if(!response.ok) throw Object.assign(new Error("Groq provider request failed"),{status:response.status});
            answer=String(data.choices?.[0]?.message?.content || "").trim();
          } else {
            const data=await env.AI.run(model,{messages:[{role:"user",content:prompt}]});
            answer=String(data?.response || data?.result?.response || "").trim();
          }
          if(!answer) throw new Error("Provider returned an empty answer");
          await audit(db,user.sub,"ai_provider_success",provider,"AI request completed through configured provider","ai");
          return json({text:answer,provider,model});
        } catch(error) {
          const status=Number(error.status || 0);
          failures.push(provider+"_attempt_"+(attempt+1)+(status ? "_http_"+status : "_error"));
          if(attempt===0 && (status===0 || status===408 || status===429 || status>=500)) await new Promise(resolve=>setTimeout(resolve,350));
          else break;
        }
      }
    }
    await audit(db,user.sub,"ai_provider_exhausted",null,"All configured AI providers failed or were not configured","ai");
    fail("No enabled AI provider is available. Admin must add a provider in the AI Registry, save its API key, run Test, enable it, then retry.",503);
  }

  const assertRoomActive=async chatId=>{
    const room=await db.prepare("SELECT starts_at AS startsAt,expires_at AS expiresAt FROM vip_rooms WHERE chat_id=?").bind(chatId).first();
    if(!room) return;
    if(Date.parse(room.startsAt)>Date.now()) fail("Red Room has not started yet.",425);
    if(Date.parse(room.expiresAt)<=Date.now()) fail("Red Room has expired.",410);
  };

  if(path==="/v1/admin/wallpapers" && method==="POST") {
    adminOnly();
    await ensureWallpaperTable();
    const b=await bodyJson(req);
    const title=String(b.title || "").trim().slice(0,80);
    const mimeType=String(b.mimeType || "").toLowerCase();
    const encoded=String(b.imageBase64 || "");
    if(title.length<1) fail("Wallpaper name is required.",400);
    if(mimeType!=="image/jpeg" && mimeType!=="image/png" && mimeType!=="image/webp") fail("Only JPEG, PNG or WebP images are supported.",415);
    if(!encoded || encoded.length>1700000 || !/^[A-Za-z0-9+/]*={0,2}$/.test(encoded)) fail("Wallpaper image payload is invalid or too large.",413);
    let image;
    try { const raw=atob(encoded); image=Uint8Array.from(raw,ch=>ch.charCodeAt(0)); } catch { fail("Wallpaper image could not be decoded.",400); }
    if(image.length<100 || image.length>1200000) fail("Compressed wallpaper must be between 100 bytes and 1.2 MB.",413);
    const count=await db.prepare("SELECT COUNT(*) AS total FROM vip_wallpapers").first();
    if(Number(count?.total || 0)>=100) fail("Maximum 100 shared wallpapers reached.",409);
    const id="shared_"+randomId().replace(/-/g,"");
    await db.prepare("INSERT INTO vip_wallpapers(wallpaper_id,title,mime_type,image) VALUES(?,?,?,?)").bind(id,title,mimeType,image).run();
    await putSetting(db,"vip_wallpaper_default_id",id);
    await audit(db,user.sub,"admin_wallpaper_published",id,"Published a shared wallpaper and set it as the default for users without a personal override","admin-wallpaper");
    return json({saved:true,wallpaper:{id,title,mimeType,createdAt:new Date().toISOString()}},201);
  }
  if(path.startsWith("/v1/admin/wallpapers/") && method==="DELETE") {
    adminOnly();
    await ensureWallpaperTable();
    const id=decodeURIComponent(path.slice("/v1/admin/wallpapers/".length));
    if(!/^shared_[A-Za-z0-9_-]+$/.test(id)) fail("Wallpaper ID is invalid.",400);
    const result=await db.prepare("DELETE FROM vip_wallpapers WHERE wallpaper_id=?").bind(id).run();
    if(!result.meta?.changes) fail("Wallpaper not found.",404);
    if((await setting(db,"vip_wallpaper_default_id"))===id) {
      const next=await db.prepare("SELECT wallpaper_id FROM vip_wallpapers ORDER BY created_at DESC LIMIT 1").first();
      await putSetting(db,"vip_wallpaper_default_id",next?.wallpaper_id || "");
    }
    await audit(db,user.sub,"admin_wallpaper_deleted",id,"Removed a shared wallpaper","admin-wallpaper");
    return json({deleted:true,id});
  }

  if(path==="/v1/policy/accept" && method==="POST") {
    const b=await bodyJson(req), version=Number(b.version);
    let published={}; try { published=JSON.parse((await setting(db,"policy_published")) || "{}"); } catch {}
    const pages=Array.isArray(published.pages)?published.pages:[];
    const currentVersion=Number(published.version || 0);
    if(currentVersion<1 || pages.length===0) fail("The administrator has not published a policy yet.",409);
    if(b.consent!==true) fail("Explicit policy confirmation is required.",400);
    if(!Number.isInteger(version) || version!==currentVersion) fail("Policy version changed. Please review the latest policy.",409);
    await putSetting(db,"policy_acceptance:"+user.sub,JSON.stringify({version,acceptedAt:new Date().toISOString()}));
    return json({accepted:true,version});
  }
  if(path==="/v1/policy/reject" && method==="POST") {
    const b=await bodyJson(req), version=Number(b.version);
    let published={}; try { published=JSON.parse((await setting(db,"policy_published")) || "{}"); } catch {}
    const pages=Array.isArray(published.pages)?published.pages:[];
    const currentVersion=Number(published.version || 0);
    if(currentVersion<1 || pages.length===0) fail("The administrator has not published a policy yet.",409);
    if(!Number.isInteger(version) || version!==currentVersion) fail("Policy version changed. Please review the latest policy.",409);
    await db.batch([
      db.prepare("DELETE FROM app_settings WHERE key=?").bind("policy_acceptance:"+user.sub),
      db.prepare("INSERT INTO app_settings(key,value,updated_at) VALUES(?,?,CURRENT_TIMESTAMP) ON CONFLICT(key) DO UPDATE SET value=excluded.value,updated_at=CURRENT_TIMESTAMP").bind("policy_rejection:"+user.sub,JSON.stringify({version,rejectedAt:new Date().toISOString()}))
    ]);
    return json({rejected:true,version,signOutRequired:true});
  }
  if(path==="/v1/admin/policy" && method==="GET") {
    adminOnly();
    let draft={},published={};
    try { draft=JSON.parse((await setting(db,"policy_draft")) || "{}"); } catch {}
    try { published=JSON.parse((await setting(db,"policy_published")) || "{}"); } catch {}
    return json({draft,published});
  }
  if(path==="/v1/admin/policy" && method==="PATCH") {
    adminOnly();
    const b=await bodyJson(req), pages=Array.isArray(b.pages)?b.pages:[];
    if(pages.length<1 || pages.length>100) fail("Policy must contain at least one page and no more than 100 pages.",400);
    const clean=[], ids=new Set(); let total=0;
    for(let i=0;i<pages.length;i++) {
      const p=pages[i] || {}, id=String(p.id || "page-"+(i+1)).slice(0,80);
      const title=String(p.title || "").trim().slice(0,160), content=String(p.content || "").trim();
      if(!title || !content || content.length>30000 || ids.has(id)) fail("Every policy page needs a unique ID, title and content (maximum 30,000 characters per page).",400);
      ids.add(id); total+=title.length+content.length; clean.push({id,title,content,order:i+1});
    }
    if(total>250000) fail("Policy draft is too large (maximum 250,000 characters).",413);
    const draft={pages:clean,updatedAt:new Date().toISOString(),updatedBy:user.sub};
    await putSetting(db,"policy_draft",JSON.stringify(draft));
    await audit(db,user.sub,"policy_draft_updated",null,"Created or edited policy draft with "+clean.length+" pages; page IDs: "+clean.map(p=>p.id).join(","),"admin-policy");
    return json({saved:true,draft});
  }
  if(path==="/v1/admin/policy" && method==="DELETE") {
    adminOnly();
    await db.batch([
      db.prepare("DELETE FROM app_settings WHERE key IN ('policy_draft','policy_published')"),
      db.prepare("DELETE FROM app_settings WHERE key LIKE 'policy_acceptance:%' OR key LIKE 'policy_rejection:%'")
    ]);
    await audit(db,user.sub,"policy_deleted",null,"Deleted policy draft and published policy; purged associated user consent/rejection records while retaining security audit events","admin-policy");
    return json({deleted:true,userPolicyRecordsPurged:true,securityAuditRetained:true});
  }
  if(path==="/v1/admin/policy/publish" && method==="POST") {
    adminOnly();
    let draft={}; try { draft=JSON.parse((await setting(db,"policy_draft")) || "{}"); } catch {}
    if(!Array.isArray(draft.pages) || !draft.pages.length) fail("Save at least one policy page before publishing.",400);
    let previous={}; try { previous=JSON.parse((await setting(db,"policy_published")) || "{}"); } catch {}
    const published={version:Number(previous.version || 0)+1,publishedAt:new Date().toISOString(),pages:draft.pages};
    await putSetting(db,"policy_published",JSON.stringify(published));
    await audit(db,user.sub,"policy_published",null,"Privacy policy version "+published.version+" published","admin-policy");
    return json({published:true,policy:published});
  }
  if(path==="/v1/ui-config" && method==="GET") {
    const defaults={preset:"royal_emerald",bubbleRadius:16,messageSpacing:5,iconVerticalOffset:0,showSenderName:true,showTimestamps:true,showDeliveryStatus:true,screenshotProtectionEnabled:false};
    const validPresets=["royal_emerald","midnight_blue","champagne","light_pearl"];
    const defaultGenderPresets={"Male":"royal_emerald","Female":"royal_emerald","Other / Non-binary":"royal_emerald","Prefer not to say":"royal_emerald"};
    let stored={}; try { stored=JSON.parse((await setting(db,"admin_ui_config")) || "{}"); } catch {}
    const profile=await db.prepare("SELECT gender FROM users WHERE user_id=?").bind(user.sub).first();
    const gender=String(profile?.gender || "Prefer not to say");
    const savedMap=stored.genderPresets && typeof stored.genderPresets==="object" ? stored.genderPresets : {};
    const genderPresets={...defaultGenderPresets};
    for(const key of Object.keys(defaultGenderPresets)) if(validPresets.includes(savedMap[key])) genderPresets[key]=savedMap[key];
    const preset=genderPresets[gender] || (validPresets.includes(stored.preset) ? stored.preset : defaults.preset);
    return json({uiConfig:{...defaults,...stored,preset,gender,genderPresets}});
  }
  if(path==="/v1/admin/ui-config" && method==="GET") {
    adminOnly();
    let uiConfig={}; try { uiConfig=JSON.parse((await setting(db,"admin_ui_config")) || "{}"); } catch {}
    const defaults={preset:"royal_emerald",bubbleRadius:16,messageSpacing:5,iconVerticalOffset:0,showSenderName:true,showTimestamps:true,showDeliveryStatus:true,screenshotProtectionEnabled:false};
    const defaultGenderPresets={"Male":"royal_emerald","Female":"royal_emerald","Other / Non-binary":"royal_emerald","Prefer not to say":"royal_emerald"};
    return json({uiConfig:{...defaults,...uiConfig,genderPresets:{...defaultGenderPresets,...(uiConfig.genderPresets || {})}}});
  }
  if(path==="/v1/admin/ui-config" && method==="PATCH") {
    adminOnly();
    const b=await bodyJson(req);
    let current={}; try { current=JSON.parse((await setting(db,"admin_ui_config")) || "{}"); } catch {}
    const validPresets=["royal_emerald","midnight_blue","champagne","light_pearl"];
    const defaultGenderPresets={"Male":"royal_emerald","Female":"royal_emerald","Other / Non-binary":"royal_emerald","Prefer not to say":"royal_emerald"};
    const currentMap=current.genderPresets && typeof current.genderPresets==="object" ? current.genderPresets : {};
    const next={preset:"royal_emerald",bubbleRadius:16,messageSpacing:5,iconVerticalOffset:0,showSenderName:true,showTimestamps:true,showDeliveryStatus:true,screenshotProtectionEnabled:false,...current,
      genderPresets:{...defaultGenderPresets,...currentMap}};
    if(typeof b.preset==="string" && validPresets.includes(b.preset)) next.preset=b.preset;
    if(b.genderPresets && typeof b.genderPresets==="object" && !Array.isArray(b.genderPresets)) {
      for(const key of Object.keys(defaultGenderPresets)) {
        const value=b.genderPresets[key];
        if(typeof value==="string" && validPresets.includes(value)) next.genderPresets[key]=value;
      }
    }
    if(Number.isFinite(Number(b.bubbleRadius))) next.bubbleRadius=Math.max(10,Math.min(28,Math.round(Number(b.bubbleRadius))));
    if(Number.isFinite(Number(b.messageSpacing))) next.messageSpacing=Math.max(2,Math.min(16,Math.round(Number(b.messageSpacing))));
    if(Number.isFinite(Number(b.iconVerticalOffset))) next.iconVerticalOffset=Math.max(-12,Math.min(12,Math.round(Number(b.iconVerticalOffset))));
    for(const key of ["showSenderName","showTimestamps","showDeliveryStatus","screenshotProtectionEnabled"]) if(typeof b[key]==="boolean") next[key]=b[key];
    await putSetting(db,"admin_ui_config",JSON.stringify(next));
    await audit(db,user.sub,"admin_ui_config_updated",null,"Shared chat appearance and gender defaults updated","admin-ui");
    return json({saved:true,uiConfig:next});
  }
  if(path==="/v1/admin/chats" && method==="GET") {
    adminOnly();
    const q=String(url.searchParams.get("q") || "").trim().slice(0,80);
    const like="%"+q+"%";
    // Admin is a separate identity, not a chat member. Return user chats globally
    // and provide the exact member object shape consumed by AdminControlCenter.
    const rows=await db.prepare("SELECT c.chat_id AS chatId,c.created_at AS createdAt,COALESCE(meta.chat_type,CASE WHEN (SELECT COUNT(*) FROM chat_members cm2 WHERE cm2.chat_id=c.chat_id)>2 THEN 'GROUP' ELSE 'DIRECT' END) AS chatType,COALESCE(meta.display_name,'') AS name,COALESCE(meta.icon,'👥') AS icon,(SELECT COUNT(*) FROM messages m WHERE m.chat_id=c.chat_id AND m.deleted_at IS NULL) AS messageCount,(SELECT MAX(m.created_at) FROM messages m WHERE m.chat_id=c.chat_id AND m.deleted_at IS NULL) AS lastMessageAt,(SELECT json_group_array(json_object('userId',u.user_id,'displayName',u.display_name)) FROM chat_members cm JOIN users u ON u.user_id=cm.user_id WHERE cm.chat_id=c.chat_id) AS membersJson FROM chats c LEFT JOIN chat_metadata meta ON meta.chat_id=c.chat_id WHERE NOT EXISTS(SELECT 1 FROM vip_rooms vr WHERE vr.chat_id=c.chat_id AND datetime(vr.expires_at)<=CURRENT_TIMESTAMP) AND (?='' OR c.chat_id LIKE ? OR COALESCE(meta.display_name,'') LIKE ? OR EXISTS(SELECT 1 FROM chat_members cmx JOIN users ux ON ux.user_id=cmx.user_id WHERE cmx.chat_id=c.chat_id AND (ux.user_id LIKE ? OR ux.display_name LIKE ?))) ORDER BY COALESCE((SELECT MAX(m.created_at) FROM messages m WHERE m.chat_id=c.chat_id AND m.deleted_at IS NULL),c.created_at) DESC LIMIT 200").bind(q,like,like,like,like).all();
    return json({chats:(rows.results || []).map(x=>({chatId:x.chatId,createdAt:x.createdAt,chatType:x.chatType,chatName:x.name || "VIP Chat",icon:x.icon,messageCount:Number(x.messageCount || 0),lastMessageAt:x.lastMessageAt || x.createdAt,members:JSON.parse(x.membersJson || "[]")}))});
  }
  if(path==="/v1/admin/moderation" && method==="GET") {
    adminOnly();
    const rows=await db.prepare("SELECT r.restriction_id AS restrictionId,r.user_id AS userId,u.display_name AS displayName,r.restriction_type AS type,r.reason,r.expires_at AS expiresAt,r.active,r.created_at AS createdAt FROM user_restrictions r LEFT JOIN users u ON u.user_id=r.user_id ORDER BY r.created_at DESC LIMIT 200").all();
    return json({restrictions:rows.results || []});
  }
  if(path==="/v1/admin/moderation" && method==="POST") {
    adminOnly();
    const b=await bodyJson(req), target=String(b.targetUserId || ""), action=String(b.action || "").toLowerCase(), reason=String(b.reason || "").trim().slice(0,500);
    if(!validId(target) || reason.length<3 || !["warn","ban","unban"].includes(action)) fail("Valid VIP ID, action and reason are required.",400);
    if(!(await db.prepare("SELECT 1 AS yes FROM users WHERE user_id=?").bind(target).first())) fail("VIP ID not found.",404);
    if(action==="unban") {
      await db.prepare("UPDATE user_restrictions SET active=0 WHERE user_id=? AND active=1 AND restriction_type IN ('BAN','AUTO_BLOCK')").bind(target).run();
    } else {
      const type=action==="warn" ? "WARNING" : "BAN";
      const hours=action==="warn" ? 0 : Math.max(1,Math.min(8760,Number(b.durationHours || 24)));
      const expiry=hours ? new Date(Date.now()+hours*3600000).toISOString() : null;
      await db.prepare("INSERT INTO user_restrictions(restriction_id,user_id,restriction_type,reason,expires_at,active,created_by) VALUES(?,?,?,?,?,1,?)").bind(randomId(),target,type,reason,expiry,user.sub).run();
    }
    await db.prepare("INSERT INTO admin_moderation_log(log_id,admin_id,target_user_id,action,reason) VALUES(?,?,?,?,?)").bind(randomId(),user.sub,target,action,reason).run();
    await audit(db,user.sub,"admin_moderation_"+action,target,"Admin moderation action recorded","admin-safety");
    await emit(db,[target],{type:"moderation_notice",action,reason,createdAt:new Date().toISOString(),durationHours:action==="ban"?Math.max(1,Math.min(8760,Number(b.durationHours || 24))):0});
    return json({saved:true,targetUserId:target,action});
  }

  if(path==="/v1/admin/chat-key" && method==="GET") {
    const row=await db.prepare("SELECT public_key AS publicKey FROM admin_chat_keys WHERE key_id='admin'").first();
    return json({publicKey:row?.publicKey || ""});
  }
  if(path==="/v1/admin/chat-key" && method==="POST") {
    adminOnly();
    const b=await bodyJson(req), publicKey=String(b.publicKey || "");
    if(publicKey.length<100 || publicKey.length>4096) fail("Valid Admin RSA public key required.",400);
    const existing=await db.prepare("SELECT public_key AS publicKey FROM admin_chat_keys WHERE key_id='admin'").first();
    if(existing && existing.publicKey!==publicKey) fail("Admin chat key already exists. Key rotation requires a separately approved migration.",409);
    if(!existing) {
      const raw=Uint8Array.from(atob(publicKey),c=>c.charCodeAt(0));
      const digest=await crypto.subtle.digest("SHA-256",raw);
      const fingerprint=[...new Uint8Array(digest)].map(x=>x.toString(16).padStart(2,"0")).join(":").toUpperCase();
      await db.prepare("INSERT INTO admin_chat_keys(key_id,public_key,fingerprint) VALUES('admin',?,?)").bind(publicKey,fingerprint).run();
    }
    await audit(db,user.sub,"admin_chat_public_key_registered","admin","Admin public key registered; private key remains on Admin device","admin-security");
    return json({registered:true});
  }
  if(path==="/v1/admin/messages" && method==="GET") {
    adminOnly();
    const q=String(url.searchParams.get("q") || "").trim().slice(0,80), like="%"+q+"%";
    const before=String(url.searchParams.get("before") || "").trim().slice(0,40);
    const beforeId=String(url.searchParams.get("beforeId") || "").trim().slice(0,100);
    const limit=Math.max(1,Math.min(200,Number(url.searchParams.get("limit") || 200)));
    const rows=await db.prepare("SELECT m.message_id AS messageId,m.chat_id AS chatId,m.author_id AS senderVipId,m.envelope_json AS envelopeJson,m.message_type AS messageType,m.created_at AS createdAt,m.deleted_at AS deletedAt,(SELECT json_group_array(user_id) FROM chat_members cm WHERE cm.chat_id=m.chat_id AND cm.user_id<>m.author_id) AS receiverIdsJson FROM messages m WHERE (?='' OR m.chat_id LIKE ? OR m.author_id LIKE ? OR EXISTS(SELECT 1 FROM chat_members x JOIN users u ON u.user_id=x.user_id WHERE x.chat_id=m.chat_id AND (u.user_id LIKE ? OR u.display_name LIKE ?))) AND (?='' OR m.created_at < ? OR (m.created_at = ? AND m.message_id < ?)) ORDER BY m.created_at DESC,m.message_id DESC LIMIT ?").bind(q,like,like,like,like,before,before,before,beforeId,limit).all();
    const messages=[], auditRows=[];
    for(const row of (rows.results || [])) {
      let envelope=null; try { envelope=row.envelopeJson ? JSON.parse(row.envelopeJson) : null; } catch {}
      if(!envelope || typeof envelope.ciphertext!=="string") continue;
      const receiverVipIds=JSON.parse(row.receiverIdsJson || "[]");
      messages.push({messageId:row.messageId,chatId:row.chatId,senderVipId:row.senderVipId,receiverVipIds,messageType:row.messageType,createdAt:row.createdAt,deletedAt:row.deletedAt || null,envelope});
      auditRows.push(db.prepare("INSERT INTO admin_message_access_log(access_id,admin_id,message_id,resource_id,action) VALUES(?,?,?,?,'message_list_read')").bind(randomId(),user.sub,row.messageId,row.messageId));
    }
    const adminReplies=await db.prepare("SELECT r.reply_id AS messageId,r.chat_id AS chatId,'admin' AS senderVipId,r.envelope_json AS envelopeJson,r.message_type AS messageType,r.created_at AS createdAt,r.deleted_at AS deletedAt,r.expires_at AS expiresAt,(SELECT json_group_array(user_id) FROM chat_members cm WHERE cm.chat_id=r.chat_id) AS receiverIdsJson FROM admin_chat_replies r WHERE (r.expires_at IS NULL OR datetime(r.expires_at)>CURRENT_TIMESTAMP) AND (?='' OR r.chat_id LIKE ? OR EXISTS(SELECT 1 FROM chat_members x JOIN users u ON u.user_id=x.user_id WHERE x.chat_id=r.chat_id AND (u.user_id LIKE ? OR u.display_name LIKE ?))) AND (?='' OR r.created_at < ? OR (r.created_at = ? AND r.reply_id < ?)) ORDER BY r.created_at DESC,r.reply_id DESC LIMIT ?").bind(q,like,like,like,before,before,before,beforeId,limit).all();
    for(const row of (adminReplies.results || [])) {
      let envelope=null; try { envelope=row.envelopeJson ? JSON.parse(row.envelopeJson) : null; } catch {}
      if(!envelope || typeof envelope.ciphertext!=="string") continue;
      const receiverVipIds=JSON.parse(row.receiverIdsJson || "[]");
      messages.push({messageId:row.messageId,chatId:row.chatId,senderVipId:"admin",receiverVipIds,messageType:row.messageType,createdAt:row.createdAt,deletedAt:row.deletedAt || null,envelope});
      auditRows.push(db.prepare("INSERT INTO admin_message_access_log(access_id,admin_id,message_id,resource_id,action) VALUES(?,?,NULL,?,'admin_reply_list_read')").bind(randomId(),user.sub,row.messageId));
    }
    messages.sort((a,b)=>a.createdAt.localeCompare(b.createdAt) || a.messageId.localeCompare(b.messageId));
    if(auditRows.length) await db.batch(auditRows);
    await audit(db,user.sub,"admin_messages_listed",null,"Admin fetched encrypted message envelopes for local decryption","admin-content-access");
    return json({messages,access:"Encrypted envelopes only; plaintext decryption occurs locally on the Admin device."});
  }
  const adminReplyMatch=path.match(/^\/v1\/admin\/chats\/([^/]+)\/messages$/);
  if(adminReplyMatch && method==="POST") {
    adminOnly();
    const chatId=decodeURIComponent(adminReplyMatch[1]);
    const chat=await db.prepare("SELECT chat_id AS chatId FROM chats WHERE chat_id=?").bind(chatId).first();
    if(!chat) fail("VIP chat not found.",404);
    const room=await db.prepare("SELECT starts_at AS startsAt,expires_at AS expiresAt FROM vip_rooms WHERE chat_id=?").bind(chatId).first();
    if(room && Date.parse(room.startsAt)>Date.now()) fail("Red Room has not started yet.",425);
    if(room && Date.parse(room.expiresAt)<=Date.now()) fail("Red Room has expired.",410);
    const members=await db.prepare("SELECT cm.user_id AS userId,u.public_key AS publicKey FROM chat_members cm JOIN users u ON u.user_id=cm.user_id WHERE cm.chat_id=? ORDER BY cm.user_id").bind(chatId).all();
    const recipients=members.results || [];
    if(!recipients.length || recipients.length>21) fail("This chat has no eligible recipients or exceeds the Admin reply limit.",409);
    const adminKey=await db.prepare("SELECT public_key AS publicKey FROM admin_chat_keys WHERE key_id='admin'").first();
    if(!adminKey?.publicKey) fail("Register the Admin chat encryption key on this device first.",409);
    const b=await bodyJson(req), envelope=b.envelope;
    if(!envelope || typeof envelope!=="object" || typeof envelope.ciphertext!=="string" || typeof envelope.iv!=="string" || !envelope.wrappedKeys || typeof envelope.wrappedKeys!=="object") fail("Encrypted Admin reply envelope is incomplete.",400);
    if(JSON.stringify(envelope).length>100000) fail("Admin text reply is too large.",413);
    const wrapped=envelope.wrappedKeys;
    const missing=recipients.filter(x=>!x.publicKey || typeof wrapped[x.userId]!=="string" || !wrapped[x.userId].length).map(x=>x.userId);
    if(missing.length || typeof wrapped.admin!=="string" || !wrapped.admin.length) fail("Reply must be encrypted for every chat participant and the Admin device.",400);
    const replyId=randomId();
    const chatExpiry=await db.prepare("SELECT disappearing_seconds AS disappearingSeconds FROM chats WHERE chat_id=?").bind(chatId).first();
    const expirySeconds=Number(chatExpiry?.disappearingSeconds || 0);
    const expiresAt=expirySeconds>0 ? new Date(Date.now()+expirySeconds*1000).toISOString() : null;
    await db.prepare("INSERT INTO admin_chat_replies(reply_id,chat_id,admin_id,envelope_json,message_type,expires_at) VALUES(?,?,?,?,'text',?)").bind(replyId,chatId,user.sub,JSON.stringify(envelope),expiresAt).run();
    const createdAt=new Date().toISOString();
    const memberIds=recipients.map(x=>x.userId);
    await emit(db,memberIds,{type:"message_created",chatId,message:{messageId:replyId,chatId,authorId:"admin",driveFileId:null,envelope,envelopeVersion:Number(envelope.version||1),messageType:"text",createdAt,editedAt:null,deletedAt:null,expiresAt}});
    await db.prepare("INSERT INTO admin_message_access_log(access_id,admin_id,message_id,resource_id,action) VALUES(?,?,NULL,?,'admin_reply_sent')").bind(randomId(),user.sub,replyId).run();
    await audit(db,user.sub,"admin_chat_reply_sent",replyId,"Encrypted Admin reply sent to an existing VIP conversation","admin-content-access");
    return json({message:{messageId:replyId,chatId,authorId:"admin",messageType:"text",createdAt}},201);
  }
  const featureDefaults={chat_messages:false,chat_groups:false,channels:false,chat_read_receipts:false,chat_presence:false,chat_pin:false,chat_mute:false,chat_star:false,chat_disappearing:false,chat_lock:false,chat_reports:false,chat_blocking:false,chat_link_safety:false,chat_ai_tools:false,videos_send:false,audio_voice_send:false,files_attachments:false,statuses:false,app_issue:false,wallpapers:false,app_builder:false,web_research:true,ziauddin_academic_research:false,self_awareness:false};
  async function featureEnabled(name) {
    const stored=await setting(db,"feature_enabled_"+name);
    return stored===null ? featureDefaults[name]===true : stored==="true";
  }
  async function readAdminConfigState() {
    const activeFeatures={};
    for(const name of Object.keys(featureDefaults)) activeFeatures[name]=await featureEnabled(name);
    const activeTools={};
    for(let i=1;i<=104;i++) {
      const stored=await setting(db,"tool_enabled_"+i);
      activeTools[String(i)]=stored===null ? false : stored==="true";
    }
    const active={features:activeFeatures,toolsMasterEnabled:(await setting(db,"tools_master_enabled"))==="true",tools:activeTools};
    const draft={features:{...activeFeatures},toolsMasterEnabled:active.toolsMasterEnabled,tools:{...activeTools}};
    const rawDraft=await setting(db,"admin_config_draft");
    if(rawDraft) {
      try {
        const parsed=JSON.parse(rawDraft);
        if(parsed && parsed.features && typeof parsed.features==="object" && !Array.isArray(parsed.features)) {
          for(const name of Object.keys(featureDefaults)) if(typeof parsed.features[name]==="boolean") draft.features[name]=parsed.features[name];
        }
        if(typeof parsed?.toolsMasterEnabled==="boolean") draft.toolsMasterEnabled=parsed.toolsMasterEnabled;
        if(parsed?.tools && typeof parsed.tools==="object" && !Array.isArray(parsed.tools)) {
          for(const [key,value] of Object.entries(parsed.tools)) {
            const n=Number(key);
            if(Number.isInteger(n) && n>=1 && n<=104 && typeof value==="boolean") draft.tools[String(n)]=value;
          }
        }
      } catch {}
    }
    // The Admin UI has one Agent AI master switch, not per-tool switches.
    // Canonicalize the draft so legacy partial tool settings cannot leave
    // the master visibly ON while individual Agent tools remain disabled.
    draft.toolsMasterEnabled=true;
    draft.features.chat_ai_tools=true;
    for(let i=1;i<=104;i++) draft.tools[String(i)]=true;
    return {active,draft,hasUndeployedChanges:JSON.stringify(active)!==JSON.stringify(draft)};
  }
  if(path==="/v1/app-builder/status" && method==="GET") {
    const enabled=await featureEnabled("app_builder");
    const workflowVerified=(await setting(db,"app_builder_workflow_verified"))==="true";
    const status=!enabled ? "INACTIVE" : workflowVerified ? "ACTIVE" : "NOT_READY";
    return json({status,workflowAvailable:workflowVerified,requiresConfirmation:true,
      message:status==="ACTIVE" ? "App Builder workflow is enabled. Requirements and a build plan must be reviewed before any repository changes." :
        status==="INACTIVE" ? "App Builder is currently disabled by Admin." :
        "App Builder intent is recognized, but the build workflow is not configured yet."});
  }
  if(path==="/v1/app-builder/confirm" && method==="POST") {
    await requireFeature("app_builder");
    const b=await bodyJson(req);
    const request=String(b.request || "").trim();
    const purpose=String(b.purpose || "").trim();
    const platform=String(b.platform || "").trim();
    const features=String(b.features || "").trim();
    if(b.confirmed!==true || b.userConfirmed!==true) fail("Explicit user confirmation is required.",400);
    if(request.length<5 || request.length>1000 || purpose.length<10 || purpose.length>2000 ||
       !platform || platform.length>80 || features.length<5 || features.length>4000) {
      fail("App Builder requirements are incomplete or exceed the allowed limits.",400);
    }
    const approvalId=randomId();
    await audit(db,user.sub,"app_builder_plan_confirmed",null,"User explicitly approved an App Builder plan; no build action was executed.","app-builder");
    return json({confirmed:true,approvalId,executionStarted:false,workflowAvailable:false,
      message:"Plan approval recorded. Build execution is not configured; no repository or build action was performed."});
  }
  if(path==="/v1/research" && method==="POST") {
    const b=await bodyJson(req), query=String(b.query || "").trim();
    const mode=String(b.mode || "web").toLowerCase();
    if(!query || query.length>500) fail("Research query must contain 1–500 characters.",400);
    if(!["web","ziauddin_board"].includes(mode)) fail("Unsupported research mode.",400);
    await requireFeature("web_research");
    if(mode==="ziauddin_board") await requireFeature("ziauddin_academic_research");
    try {
      const result=await searchPublicWeb(query,{maxResults:8,timeoutMs:5000,maxBytes:1000000});
      await audit(db,user.sub,mode==="ziauddin_board"?"ziauddin_academic_research":"public_web_research",null,"Public research request","research");
      return json({...result,researchMode:mode});
    } catch(error) {
      const code=String(error?.message || "");
      const safeCode=["RESEARCH_TIMEOUT","RESEARCH_CONTENT_TYPE_UNSUPPORTED","RESEARCH_RESPONSE_TOO_LARGE"].includes(code) ? code : "RESEARCH_UPSTREAM_UNAVAILABLE";
      return json({results:[],blockedForPrivacy:false,errorCode:safeCode,searchProvider:"DuckDuckGo",researchMode:mode},503);
    }
  }
  // Function declaration is hoisted because Admin provider routes call this
  // helper before the later research/AI route section is reached.
  async function getAiProviderKey(provider) {
    const packed=await setting(db,"ai_key_"+provider+"_enc");
    return packed ? await decryptSecret(packed,env) : "";
  }
  async function requireFeature(name) {
    if(!(await featureEnabled(name))) {
      const label=({web_research:"Web Research Engine",ziauddin_academic_research:"Ziauddin Board Academic Research",self_awareness:"Self-Awareness",app_builder:"App Builder"})[name] || name.replace(/_/g," ");
      fail(label+" is disabled by Admin. Enable it in Admin, Save, then Deploy to Users.",403);
    }
  }

  const selfAwarenessFields=["likes","listensTo","dislikes","communicationPreferences","learningPreferences","interests","selfDescription"];
  const selfAwarenessDefaultPolicy={version:1,allowedFields:selfAwarenessFields,disclosure:"Only information you write yourself is stored. No private chats, browsing history, inferred personality or sensitive traits are analyzed. If you consent, the same summary is visible to you and authorized Admins."};
  async function getSelfAwarenessPolicy() {
    let stored={};
    try { stored=JSON.parse((await setting(db,"self_awareness_policy")) || "{}"); } catch {}
    const allowed=Array.isArray(stored.allowedFields) ? stored.allowedFields.filter(x=>selfAwarenessFields.includes(x)) : selfAwarenessFields;
    return {version:1,allowedFields:allowed,disclosure:selfAwarenessDefaultPolicy.disclosure};
  }
  function cleanSelfAwarenessValue(value) {
    return typeof value==="string" ? value.trim().slice(0,400) : "";
  }
  function parseSelfAwarenessProfile(raw) {
    try {
      const value=JSON.parse(raw || "null");
      if(!value || value.consented!==true || !value.fields || typeof value.fields!=="object") return null;
      return value;
    } catch { return null; }
  }
  if(path==="/v1/self-awareness" && method==="GET") {
    const enabled=await featureEnabled("self_awareness");
    const policy=await getSelfAwarenessPolicy();
    if(!enabled) return json({enabled:false,consentRequired:true,policy,profile:null});
    const storedProfile=parseSelfAwarenessProfile(await setting(db,"self_awareness_profile:"+user.sub));
    const profile=storedProfile ? Object.fromEntries(Object.entries(storedProfile.fields).filter(([key])=>policy.allowedFields.includes(key))) : null;
    return json({enabled:true,consentRequired:!storedProfile,policy,profile:storedProfile ? {consented:true,consentedAt:storedProfile.consentedAt,updatedAt:storedProfile.updatedAt,fields:profile,summary:profile} : null});
  }
  if(path==="/v1/self-awareness" && method==="PUT") {
    await requireFeature("self_awareness");
    const b=await bodyJson(req);
    if(b.consent!==true) fail("Explicit consent is required before sharing a self-awareness summary with Admin.",400);
    const policy=await getSelfAwarenessPolicy();
    const supplied=b.fields && typeof b.fields==="object" && !Array.isArray(b.fields) ? b.fields : {};
    const fields={};
    for(const key of policy.allowedFields) fields[key]=cleanSelfAwarenessValue(supplied[key]);
    if(!Object.values(fields).some(Boolean)) fail("Add at least one self-written preference before saving.",400);
    const now=new Date().toISOString();
    const previous=parseSelfAwarenessProfile(await setting(db,"self_awareness_profile:"+user.sub));
    const profile={consented:true,consentedAt:previous?.consentedAt || now,updatedAt:now,fields,summary:fields};
    await putSetting(db,"self_awareness_profile:"+user.sub,JSON.stringify(profile));
    await audit(db,user.sub,"self_awareness_profile_saved",null,"User saved a consent-based self-written preference summary; no chat analysis or personality inference was performed.","self-awareness");
    return json({saved:true,enabled:true,profile:{consented:true,consentedAt:profile.consentedAt,updatedAt:now,fields,summary:fields},policy});
  }
  if(path==="/v1/self-awareness" && method==="DELETE") {
    await putSetting(db,"self_awareness_profile:"+user.sub,"");
    await audit(db,user.sub,"self_awareness_consent_revoked",null,"User revoked sharing consent and cleared the self-awareness summary.","self-awareness");
    return json({deleted:true,consentRevoked:true});
  }
  if(path==="/v1/admin/self-awareness/policy" && method==="GET") {
    adminOnly();
    const configState=await readAdminConfigState();
    return json({enabled:await featureEnabled("self_awareness"),draftEnabled:configState.draft.features.self_awareness,requiresDeploy:configState.hasUndeployedChanges,policy:await getSelfAwarenessPolicy()});
  }
  if(path==="/v1/admin/self-awareness/policy" && method==="PATCH") {
    adminOnly();
    const b=await bodyJson(req);
    if(typeof b.enabled!=="boolean") fail("Admin master switch value is required.",400);
    const requested=Array.isArray(b.allowedFields) ? b.allowedFields : selfAwarenessFields;
    if(requested.some(x=>!selfAwarenessFields.includes(x)) || requested.length===0 || new Set(requested).size!==requested.length) fail("Policy fields are invalid.",400);
    const policy={version:1,allowedFields:requested,updatedAt:new Date().toISOString(),updatedBy:user.sub};
    await putSetting(db,"self_awareness_policy",JSON.stringify(policy));
    // Apply policy edits immediately to all stored profiles: disallowed fields are purged,
    // not merely hidden, so they cannot reappear if Admin later re-enables a category.
    const existingProfiles=await db.prepare("SELECT key,value FROM app_settings WHERE key LIKE 'self_awareness_profile:%'").all();
    for(const row of existingProfiles.results || []) {
      const profile=parseSelfAwarenessProfile(row.value);
      if(!profile) continue;
      const filtered={};
      for(const key of requested) if(typeof profile.fields?.[key]==="string") filtered[key]=profile.fields[key];
      await putSetting(db,row.key,JSON.stringify({...profile,fields:filtered,summary:filtered}));
    }
    const configState=await readAdminConfigState();
    configState.draft.features.self_awareness=b.enabled;
    await putSetting(db,"admin_config_draft",JSON.stringify(configState.draft));
    await audit(db,user.sub,"self_awareness_policy_updated",null,"Admin updated self-awareness policy draft; feature activation requires Deploy to Users.","admin-self-awareness");
    return json({saved:true,enabled:await featureEnabled("self_awareness"),draftEnabled:configState.draft.features.self_awareness,requiresDeploy:true,policy:await getSelfAwarenessPolicy(),appliesImmediately:false});
  }
  if(path.startsWith("/v1/admin/users/") && path.endsWith("/self-awareness") && method==="GET") {
    adminOnly();
    const target=decodeURIComponent(path.slice("/v1/admin/users/".length,-"/self-awareness".length));
    if(!validId(target)) fail("Valid 7-digit VIP ID required.",400);
    const account=await db.prepare("SELECT user_id AS userId,display_name AS displayName,gender,created_at AS createdAt,last_seen AS lastSeen,role FROM users WHERE user_id=?").bind(target).first();
    if(!account) fail("User not found.",404);
    const enabled=await featureEnabled("self_awareness");
    const storedProfile=enabled ? parseSelfAwarenessProfile(await setting(db,"self_awareness_profile:"+target)) : null;
    const policy=await getSelfAwarenessPolicy();
    const fields=storedProfile ? Object.fromEntries(Object.entries(storedProfile.fields).filter(([key])=>policy.allowedFields.includes(key))) : null;
    await audit(db,user.sub,"admin_self_awareness_profile_viewed",target,"Admin viewed a consented self-written preference summary.","admin-self-awareness");
    return json({enabled,account,consented:!!storedProfile,profile:storedProfile ? {consentedAt:storedProfile.consentedAt,updatedAt:storedProfile.updatedAt,fields,summary:fields} : null});
  }

  if(path==="/v1/safety/link-event" && method==="POST") {
    await requireFeature("chat_link_safety");
    const b=await bodyJson(req), risk=String(b.riskLevel || "SUSPICIOUS").toUpperCase();
    const signalCount=Math.max(1,Math.min(5,Number(b.signalCount || 1)));
    if(!["SUSPICIOUS","HIGH"].includes(risk)) fail("Unsupported link risk level.",400);
    await db.prepare("INSERT INTO link_guard_events(event_id,user_id,risk_level,signal_count) VALUES(?,?,?,?)").bind(randomId(),user.sub,risk,signalCount).run();
    const recent=await db.prepare("SELECT COUNT(*) AS score FROM link_guard_events WHERE user_id=? AND created_at>=datetime('now','-15 minutes')").bind(user.sub).first();
    const score=Number(recent?.score || 0);
    let autoBlocked=false;
    if(score>=3) {
      const active=await db.prepare("SELECT 1 AS yes FROM user_restrictions WHERE user_id=? AND active=1 AND restriction_type='AUTO_BLOCK' AND (expires_at IS NULL OR datetime(expires_at)>CURRENT_TIMESTAMP) LIMIT 1").bind(user.sub).first();
      if(!active) {
        await db.prepare("INSERT INTO user_restrictions(restriction_id,user_id,restriction_type,reason,expires_at,active,created_by) VALUES(?,?,'AUTO_BLOCK','Repeated suspicious-link signals',?,1,'system')").bind(randomId(),user.sub,new Date(Date.now()+24*3600000).toISOString()).run();
        autoBlocked=true;
      }
    }
    await audit(db,user.sub,"link_guard_signal",null,"Client reported suspicious link indicators; raw message and URL were not sent","chat-safety");
    return json({recorded:true,riskScore:score,autoBlocked,blockedHours:autoBlocked?24:0});
  }
  if(path==="/v1/vip-rooms" && method==="POST") {
    const b=await bodyJson(req);
    const requestedDuration=Number(b.durationMinutes);
    if(!Number.isInteger(requestedDuration) || requestedDuration<1 || requestedDuration>43200) fail("Select a Red Room expiry duration (30m, 1h, 2h, 20h or a custom duration up to 30 days).",400);
    const durationMinutes=requestedDuration;
    const maxMembers=Math.max(2,Math.min(20,Number(b.maxMembers || 20)));
    const name=String(b.name || "Red Room").trim().slice(0,48) || "Red Room";
    const startsAt=b.startsAt ? new Date(b.startsAt) : new Date();
    if(!Number.isFinite(startsAt.getTime()) || startsAt.getTime()<Date.now()-60000 || startsAt.getTime()>Date.now()+90*86400000) fail("Room start time must be now or within the next 90 days.",400);
    const expiresAt=new Date(startsAt.getTime()+durationMinutes*60000).toISOString();
    const roomId=randomId(), chatId=randomId();
    const code=String(crypto.getRandomValues(new Uint32Array(1))[0] % 1000000).padStart(6,"0");
    const digest=await crypto.subtle.digest("SHA-256",utf8(String(env.JWT_SECRET)+":"+code));
    const codeHash=b64u(digest);
    await db.batch([
      db.prepare("INSERT INTO chats(chat_id,created_by) VALUES(?,?)").bind(chatId,user.sub),
      db.prepare("INSERT INTO chat_members(chat_id,user_id) VALUES(?,?)").bind(chatId,user.sub),
      db.prepare("INSERT INTO chat_metadata(chat_id,chat_type,display_name,icon) VALUES(?,'GROUP',?,'🔐')").bind(chatId,name),
      db.prepare("INSERT INTO vip_rooms(room_id,chat_id,created_by,code_hash,starts_at,expires_at,max_members) VALUES(?,?,?,?,?,?,?)").bind(roomId,chatId,user.sub,codeHash,startsAt.toISOString(),expiresAt,maxMembers),
      db.prepare("INSERT INTO vip_room_members(room_id,user_id) VALUES(?,?)").bind(roomId,user.sub)
    ]);
    await audit(db,user.sub,"secret_room_created",roomId,"Temporary Red Room created with scheduled start and expiry","red-rooms");
    return json({roomId,chatId,roomCode:code,startsAt:startsAt.toISOString(),expiresAt,durationMinutes,maxMembers,name,serverNow:new Date().toISOString()},201);
  }
  if(path==="/v1/vip-rooms/join" && method==="POST") {
    const b=await bodyJson(req), code=String(b.roomCode || "").trim();
    if(code.length!==6 || [...code].some(c=>c<"0" || c>"9")) fail("6-digit room code required.",400);
    const attempts=await db.prepare("SELECT COUNT(*) AS count FROM vip_room_attempts WHERE user_id=? AND attempted_at>=datetime('now','-10 minutes') AND succeeded=0").bind(user.sub).first();
    if(Number(attempts?.count || 0)>=10) fail("Too many room-code attempts. Try again later.",429);
    const digest=await crypto.subtle.digest("SHA-256",utf8(String(env.JWT_SECRET)+":"+code));
    const codeHash=b64u(digest);
    const room=await db.prepare("SELECT room_id AS roomId,chat_id AS chatId,created_by AS createdBy,starts_at AS startsAt,expires_at AS expiresAt,max_members AS maxMembers FROM vip_rooms WHERE code_hash=? AND datetime(expires_at)>CURRENT_TIMESTAMP").bind(codeHash).first();
    await db.prepare("INSERT INTO vip_room_attempts(attempt_id,user_id,succeeded) VALUES(?,?,?)").bind(randomId(),user.sub,room?1:0).run();
    if(!room) fail("Room code invalid or expired.",404);
    const count=await db.prepare("SELECT COUNT(*) AS count FROM vip_room_members WHERE room_id=?").bind(room.roomId).first();
    if(Number(count?.count || 0)>=Number(room.maxMembers)) fail("This VIP room is full.",409);
    await db.batch([
      db.prepare("INSERT OR IGNORE INTO vip_room_members(room_id,user_id) VALUES(?,?)").bind(room.roomId,user.sub),
      db.prepare("INSERT OR IGNORE INTO chat_members(chat_id,user_id) VALUES(?,?)").bind(room.chatId,user.sub)
    ]);
    await emit(db,await chatMembers(db,room.chatId),{type:"vip_room_member_joined",roomId:room.roomId,chatId:room.chatId,userId:user.sub});
    return json({joined:true,...room,serverNow:new Date().toISOString()});
  }
  if(path==="/v1/vip-rooms" && method==="GET") {
    const rows=await db.prepare("SELECT r.room_id AS roomId,r.chat_id AS chatId,r.created_by AS createdBy,r.starts_at AS startsAt,r.expires_at AS expiresAt,COALESCE(m.display_name,'Red Room') AS name,(SELECT COUNT(*) FROM vip_room_members x WHERE x.room_id=r.room_id) AS memberCount FROM vip_rooms r JOIN vip_room_members mine ON mine.room_id=r.room_id AND mine.user_id=? LEFT JOIN chat_metadata m ON m.chat_id=r.chat_id WHERE datetime(r.expires_at)>CURRENT_TIMESTAMP ORDER BY r.created_at DESC").bind(user.sub).all();
    return json({rooms:rows.results || []});
  }
  if(path==="/v1/devices/push-token" && method==="POST") {
    const b=await bodyJson(req), tokenValue=String(b.token || "").trim(), platform=String(b.platform || "ANDROID").toUpperCase();
    if(tokenValue.length<40 || tokenValue.length>4096 || !["ANDROID","IOS","WEB"].includes(platform)) fail("Valid push token and platform required.",400);
    await db.prepare("INSERT INTO push_devices(device_id,user_id,provider,token,platform) VALUES(?,?, 'FCM',?,?) ON CONFLICT(user_id,token) DO UPDATE SET updated_at=CURRENT_TIMESTAMP,platform=excluded.platform").bind(randomId(),user.sub,tokenValue,platform).run();
    return json({registered:true,provider:"FCM"});
  }

  async function toolEnabled(number) {
    const master=await setting(db,"tools_master_enabled");
    const individual=await setting(db,"tool_enabled_"+number);
    return master==="true" && (individual===null || individual==="true");
  }
  if(path==="/v1/user/messaging-status" && method==="GET") {
    const enabled=(await setting(db,"user_messages_enabled:"+user.sub))!=="false";
    return json({enabled});
  }
  if(path==="/v1/features" && method==="GET") {
    const features={};
    for(const name of Object.keys(featureDefaults)) features[name]=await featureEnabled(name);
    const master=(await setting(db,"tools_master_enabled"))==="true";
    return json({features,toolsMasterEnabled:master});
  }
  async function requireToolEnabled(number) {
    if(!Number.isInteger(number) || number<1 || number>104) fail("Tool number must be between 1 and 104.",400);
    const master=(await setting(db,"tools_master_enabled"))==="true";
    const individual=await setting(db,"tool_enabled_"+number);
    if(!master) {
      await audit(db,user.sub,"tool_blocked","tool_"+number,"Agent AI Tools master switch is OFF","agent-tool");
      fail("Agent AI Tools Master is OFF. Admin must enable it, Save, then Deploy to Users.",403);
    }
    if(individual!=="true") {
      await audit(db,user.sub,"tool_blocked","tool_"+number,"Individual Agent AI tool is not explicitly enabled","agent-tool");
      fail("This Agent AI tool is disabled by Admin. Enable it, Save, then Deploy to Users.",403);
    }
    await audit(db,user.sub,"tool_authorized","tool_"+number,"","agent-tool");
    return true;
  }
  if(path==="/v1/tools/authorize" && method==="POST") {
    const b=await bodyJson(req), number=Number(b.toolNumber);
    await requireToolEnabled(number);
    return json({allowed:true,toolNumber:number});
  }
  if(path==="/v1/admin/config" && method==="GET") {
    adminOnly();
    const state=await readAdminConfigState();
    return json({...state.draft,active:state.active,hasUndeployedChanges:state.hasUndeployedChanges});
  }
  if(path==="/v1/admin/config" && method==="PATCH") {
    adminOnly();
    const b=await bodyJson(req);
    const state=await readAdminConfigState();
    const draft=state.draft;
    // Agent AI master is intentionally locked ON. Local Algorithm mode controls
    // study usage; this switch must never disable the registered tool set.
    draft.toolsMasterEnabled=true;
    draft.features.chat_ai_tools=true;
    for(let i=1;i<=104;i++) draft.tools[String(i)]=true;
    if(b.features && typeof b.features==="object" && !Array.isArray(b.features)) {
      for(const name of Object.keys(featureDefaults)) if(typeof b.features[name]==="boolean") draft.features[name]=b.features[name];
    }
    if(b.tools && typeof b.tools==="object" && !Array.isArray(b.tools)) {
      for(const [key,value] of Object.entries(b.tools)) {
        const n=Number(key);
        if(Number.isInteger(n) && n>=1 && n<=104 && typeof value==="boolean") draft.tools[String(n)]=value;
      }
    }
    await putSetting(db,"admin_config_draft",JSON.stringify(draft));
    const hasUndeployedChanges=JSON.stringify(state.active)!==JSON.stringify(draft);
    await audit(db,user.sub,"admin_config_draft_saved",null,"Saved feature and tool availability draft; active user settings were not changed","admin");
    return json({saved:true,draft,hasUndeployedChanges});
  }
  if(path==="/v1/admin/config/deploy" && method==="POST") {
    adminOnly();
    const state=await readAdminConfigState();
    const draft=state.draft;
    const updates=[];
    const addSetting=(key,value)=>updates.push(db.prepare("INSERT INTO app_settings(key,value,updated_at) VALUES(?,?,CURRENT_TIMESTAMP) ON CONFLICT(key) DO UPDATE SET value=excluded.value,updated_at=CURRENT_TIMESTAMP").bind(key,String(value)));
    for(const name of Object.keys(featureDefaults)) {
      const enabled=name==="chat_ai_tools" ? draft.toolsMasterEnabled===true : draft.features[name]===true;
      addSetting("feature_enabled_"+name,enabled);
    }
    const agentToolsEnabled=true;
    addSetting("tools_master_enabled",true);
    // The Agent AI master remains ON; local Algorithm mode is the cost-saving default.
    for(let i=1;i<=104;i++) addSetting("tool_enabled_"+i,true);
    const deployedAt=new Date().toISOString();
    addSetting("admin_config_published",JSON.stringify({deployedAt,config:draft}));
    await db.batch(updates);
    await audit(db,user.sub,"admin_config_deployed",null,"Deployed saved feature and tool availability to all users","admin");
    return json({deployed:true,deployedAt,hasUndeployedChanges:false,active:draft});
  }
  const buildAdminExport = async () => {
    const rows=await db.prepare("SELECT u.user_id AS userId,u.display_name AS displayName,u.gender,u.role,u.created_at AS createdAt,u.last_seen AS lastSeen,(SELECT COUNT(*) FROM chat_members cm WHERE cm.user_id=u.user_id) AS chatCount,(SELECT COUNT(*) FROM messages m WHERE m.chat_id IN (SELECT chat_id FROM chat_members cm2 WHERE cm2.user_id=u.user_id)) AS messageCount,(SELECT COUNT(*) FROM attachments a WHERE a.owner_id=u.user_id) AS attachmentCount,(SELECT COUNT(*) FROM statuses s WHERE s.owner_id=u.user_id) AS statusCount FROM users u ORDER BY u.created_at DESC LIMIT 2000").all();
    await audit(db,user.sub,"admin_user_data_exported",null,"Exported account and activity metadata only; no message plaintext or private files","admin-export");
    return {
      schemaVersion:1,
      generatedAt:new Date().toISOString(),
      exportScope:"user-account-and-activity-metadata",
      privacyNotice:"This export contains account identifiers, display names, role, timestamps and activity counts only. It excludes private message plaintext, private keys, attachment contents and authentication secrets.",
      users:rows.results || []
    };
  };
  if(path==="/v1/admin/export" && method==="GET") {
    adminOnly();
    return json({export:await buildAdminExport()});
  }
  if(path==="/v1/admin/export/drive" && method==="POST") {
    adminOnly();
    const payload=await buildAdminExport();
    const packed=await encryptSecret(JSON.stringify(payload),env);
    const fileName="Shahzad-premium-users-metadata-"+new Date().toISOString().replace(/[:.]/g,"-")+".enc";
    const file=await driveWrite(db,env,fileName,utf8(packed),"application/octet-stream");
    return json({saved:true,fileId:file.id,fileName:file.name,size:Number(file.size || packed.length),encrypted:true});
  }
  if(path==="/v1/admin/users" && method==="GET") {
    adminOnly();
    const rows=await db.prepare("SELECT user_id AS userId,display_name AS displayName,gender,role,created_at AS createdAt,last_seen AS lastSeen FROM users ORDER BY created_at DESC LIMIT 2000").all();
    const users=[];
    for(const row of (rows.results || [])) {
      const enabled=await setting(db,"user_messages_enabled:"+row.userId);
      users.push({...row,messagesEnabled:enabled!=="false"});
    }
    return json({users});
  }
  const userMessagesControl=path.match(/^\/v1\/admin\/users\/(\d{7})\/messages$/);
  if(userMessagesControl && method==="PATCH") {
    adminOnly();
    const target=userMessagesControl[1], body=await bodyJson(req);
    if(typeof body.enabled!=="boolean") fail("enabled must be true or false.",400);
    if(!(await db.prepare("SELECT 1 AS yes FROM users WHERE user_id=?").bind(target).first())) fail("User not found.",404);
    await putSetting(db,"user_messages_enabled:"+target,String(body.enabled));
    await audit(db,user.sub,"admin_user_messages_toggled",target,body.enabled?"Enabled user messaging":"Disabled user messaging","admin-moderation");
    return json({saved:true,userId:target,messagesEnabled:body.enabled});
  }
  if(path==="/v1/admin/analytics" && method==="GET") {
    adminOnly();
    const [textRows,mediaRows,statusRows,toolRows,activeRows]=await Promise.all([
      db.prepare("SELECT COUNT(*) AS count FROM messages WHERE deleted_at IS NULL AND lower(message_type)='text'").first(),
      db.prepare("SELECT COUNT(*) AS count FROM attachments").first(),
      db.prepare("SELECT COUNT(*) AS count FROM statuses").first(),
      db.prepare("SELECT COUNT(*) AS count FROM audit_events WHERE event_type='tool_use'").first(),
      db.prepare("SELECT COUNT(*) AS count FROM users WHERE last_seen>=datetime('now','-24 hours')").first()
    ]);
    await audit(db,user.sub,"admin_analytics_viewed",null,"Read aggregate usage counts only","admin-analytics");
    return json({generatedAt:new Date().toISOString(),textMessages:Number(textRows?.count||0),mediaUploads:Number(mediaRows?.count||0),statuses:Number(statusRows?.count||0),aiToolUses:Number(toolRows?.count||0),activeVipIds24h:Number(activeRows?.count||0)});
  }
  let adminUserMatch=path.match(/^\/v1\/admin\/users\/(\d{7})\/activity$/);
  if(adminUserMatch && method==="GET") {
    adminOnly();
    const target=adminUserMatch[1];
    await audit(db,user.sub,"admin_user_activity_inspected",target,"Read-only user activity metadata inspection","admin-inspection");
    const account=await db.prepare("SELECT user_id AS userId,display_name AS displayName,gender,created_at AS createdAt,last_seen AS lastSeen FROM users WHERE user_id=?").bind(target).first();
    if(!account) fail("User not found.",404);
    const chats=await db.prepare("SELECT c.chat_id AS chatId,c.created_at AS createdAt,(SELECT json_group_array(user_id) FROM chat_members cm WHERE cm.chat_id=c.chat_id) AS membersJson FROM chats c JOIN chat_members mine ON mine.chat_id=c.chat_id WHERE mine.user_id=? ORDER BY c.created_at DESC LIMIT 200").bind(target).all();
    const messages=await db.prepare("SELECT message_id AS messageId,chat_id AS chatId,author_id AS authorId,drive_file_id AS driveFileId,message_type AS messageType,created_at AS createdAt,edited_at AS editedAt,deleted_at AS deletedAt,CASE WHEN envelope_json IS NOT NULL THEN 'client-encrypted-in-D1' WHEN drive_file_id IS NOT NULL THEN 'client-encrypted-in-Drive' ELSE 'deleted-or-empty' END AS contentStorage FROM messages WHERE chat_id IN (SELECT chat_id FROM chat_members WHERE user_id=?) ORDER BY created_at DESC LIMIT 500").bind(target).all();
    const attachmentRows=await db.prepare("SELECT file_id AS fileId,chat_id AS chatId,file_name AS fileName,created_at AS createdAt FROM attachments WHERE owner_id=? ORDER BY created_at DESC LIMIT 300").bind(target).all();
    const attachments=[];
    for(const file of (attachmentRows.results || [])) {
      const meta=await setting(db,"attachment_meta:"+file.fileId);
      let details={}; try { details=meta ? JSON.parse(meta) : {}; } catch {}
      attachments.push({...file,mimeType:details.mimeType || "application/octet-stream",size:details.size || null});
    }
    const statuses=await db.prepare("SELECT status_id AS statusId,visibility,drive_file_id AS driveFileId,created_at AS createdAt,expires_at AS expiresAt FROM statuses WHERE owner_id=? ORDER BY created_at DESC LIMIT 100").bind(target).all();
    return json({account,chats:(chats.results||[]).map(x=>({chatId:x.chatId,createdAt:x.createdAt,memberIds:JSON.parse(x.membersJson||"[]")})),messages:messages.results||[],attachments,statuses:statuses.results||[],contentAccess:"Private message and attachment contents are end-to-end encrypted. This endpoint returns metadata and ciphertext storage references only; it cannot decrypt user content."});
  }

  let inspectMatch=path.match(/^\/v1\/admin\/messages\/([^/]+)\/inspect$/);
  if(inspectMatch && method==="GET") {
    adminOnly();
    const messageId=decodeURIComponent(inspectMatch[1]);
    const row=await db.prepare("SELECT message_id AS messageId,chat_id AS chatId,author_id AS authorId,envelope_json AS envelopeJson,drive_file_id AS driveFileId,message_type AS messageType,created_at AS createdAt,edited_at AS editedAt,deleted_at AS deletedAt FROM messages WHERE message_id=?").bind(messageId).first();
    if(!row) fail("Message not found.",404);
    let envelope=null;
    try { envelope=row.envelopeJson ? JSON.parse(row.envelopeJson) : null; } catch {}
    const version=Number(envelope?.version || 1);
    await audit(db,user.sub,"admin_message_inspected",row.authorId,"Read-only encrypted message metadata inspection; no plaintext access","admin-inspection");
    return json({
      message:{messageId:row.messageId,chatId:row.chatId,authorId:row.authorId,messageType:row.messageType,createdAt:row.createdAt,editedAt:row.editedAt,deletedAt:row.deletedAt,driveFileId:row.driveFileId,envelopeVersion:version,ciphertextPresent:typeof envelope?.ciphertext==="string",ciphertextLength:typeof envelope?.ciphertext==="string"?envelope.ciphertext.length:0,ivPresent:typeof envelope?.iv==="string",wrappedKeyCount:envelope?.wrappedKeys&&typeof envelope.wrappedKeys==="object"?Object.keys(envelope.wrappedKeys).length:0},
      access:"Read-only metadata only. End-to-end encrypted plaintext and private keys are never returned."
    });
  }
  if(path==="/v1/admin/archive" && method==="GET") {
    adminOnly();
    const target=String(url.searchParams.get("userId") || "");
    if(!/^\d{7}$/.test(target)) fail("A valid 7-digit userId is required.",400);
    await audit(db,user.sub,"admin_archive_inspected",target,"Read-only archived encrypted message metadata inspection","admin-inspection");
    const rows=await db.prepare("SELECT archive_id AS archiveId,entity_type AS entityType,entity_id AS entityId,user_id AS userId,drive_file_id AS driveFileId,payload_json AS payload,created_at AS createdAt,expires_at AS expiresAt FROM safety_archive WHERE user_id=? ORDER BY created_at DESC LIMIT 500").bind(target).all();
    return json({archive:rows.results || [],contentAccess:"Archived payloads retain their original client-side encryption. This API exposes ciphertext and metadata only."});
  }
  if(path==="/v1/account/profile" && method==="PATCH") {
    if(user.role!=="USER" || !validId(user.sub)) fail("User profile updates are available only to registered user accounts.",403);
    const b=await bodyJson(req), name=String(b.displayName || "").trim(), gender=String(b.gender || "");
    const allowedGenders=new Set(["Male","Female","Other / Non-binary","Prefer not to say"]);
    if(name.length<2 || name.length>80) fail("Name must contain 2–80 characters.",400);
    if(!allowedGenders.has(gender)) fail("Select a valid gender option.",400);
    const current=await db.prepare("SELECT user_id FROM users WHERE user_id=?").bind(user.sub).first();
    if(!current) fail("Account not found.",404);
    const sessionVersion=Number(await setting(db,"password_version:"+user.sub) || 0);
    const accessToken=await issueToken({user_id:user.sub,role:"USER",display_name:name,session_version:sessionVersion},env);
    await db.prepare("UPDATE users SET display_name=?,gender=? WHERE user_id=?").bind(name,gender,user.sub).run();
    await audit(db,user.sub,"account_profile_updated",null,"Updated own display name and gender","account-settings");
    return json({saved:true,profile:{userId:user.sub,displayName:name,gender},accessToken});
  }
  if(path==="/v1/account/password" && method==="POST") {
    if(user.role!=="USER" || !validId(user.sub)) fail("Password changes are available only to registered user accounts.",403);
    const b=await bodyJson(req), currentPassword=String(b.currentPassword || ""), newPassword=String(b.newPassword || ""), backup=b.privateKeyBackup;
    if(currentPassword.length<8 || currentPassword.length>128) fail("Enter your current password to verify this change.",400);
    if(newPassword.length<8 || newPassword.length>128) fail("New password must contain 8–128 characters.",400);
    const row=await db.prepare("SELECT display_name,password_hash,public_key FROM users WHERE user_id=?").bind(user.sub).first();
    if(!row) fail("Account not found.",404);
    if(!(await checkPassword(currentPassword,row.password_hash))) fail("Current password is incorrect.",401);
    if(!backup || typeof backup!=="object" || backup.version!==1 ||
       backup.kdf!=="PBKDF2WithHmacSHA256" || !Number.isInteger(Number(backup.iterations)) ||
       Number(backup.iterations)<100000 || Number(backup.iterations)>1000000 ||
       backup.publicKey!==row.public_key || typeof backup.salt!=="string" ||
       typeof backup.iv!=="string" || typeof backup.ciphertext!=="string") {
      fail("A valid new-password-encrypted chat-key backup is required. The password was not changed.",400);
    }
    const serializedBackup=JSON.stringify(backup);
    if(serializedBackup.length>20000) fail("Encrypted key backup payload is too large.",413);
    const newHash=await hashPassword(newPassword);
    const versionKey="password_version:"+user.sub;
    const versionRow=await db.prepare(
      "INSERT INTO app_settings(key,value,updated_at) VALUES(?, '1', CURRENT_TIMESTAMP) " +
      "ON CONFLICT(key) DO UPDATE SET value=CAST(CAST(app_settings.value AS INTEGER)+1 AS TEXT),updated_at=CURRENT_TIMESTAMP RETURNING value"
    ).bind(versionKey).first();
    const nextVersion=Number(versionRow?.value || 1);
    const accessToken=await issueToken({user_id:user.sub,role:"USER",display_name:row.display_name,session_version:nextVersion},env);
    await db.prepare("UPDATE users SET password_hash=?,private_key_backup=? WHERE user_id=?")
      .bind(newHash,serializedBackup,user.sub).run();
    await audit(db,user.sub,"account_password_rotated",null,"Changed account password and re-encrypted private chat-key backup; prior user sessions invalidated","account-security");
    return json({changed:true,accessToken,sessionsInvalidated:true});
  }
  if(path==="/v1/admin/credentials/code" && method==="POST") {
    adminOnly();
    const b=await bodyJson(req), currentCode=String(b.currentCode || ""), newCode=String(b.newCode || "");
    const storedHash=await setting(db,"admin_code_hash") || await setting(db,"admin_master_hash");
    if(!storedHash || !(await checkPassword(currentCode,storedHash))) fail("Current Admin Code is incorrect.",401);
    if(!/^[A-Za-z0-9]{4,12}$/.test(newCode)) fail("New Admin Code must be 4–12 letters or digits.",400);
    const newHash=await hashPassword(newCode);
    await putSetting(db,"admin_code_hash",newHash);
    await putSetting(db,"admin_master_hash","");
    await audit(db,user.sub,"admin_access_code_rotated",null,"Rotated the Admin access code","admin-security");
    return json({changed:true});
  }
  if(path==="/v1/account/key-backup" && method==="GET") {
    const row=await db.prepare("SELECT public_key,private_key_backup FROM users WHERE user_id=?").bind(user.sub).first();
    if(!row) fail("Account not found.",404);
    return json({publicKey:row.public_key,backup:row.private_key_backup ? JSON.parse(row.private_key_backup) : null});
  }
  if(path==="/v1/account/key-backup" && method==="POST") {
    const b=await bodyJson(req), backup=b.backup;
    if(!backup || typeof backup!=="object" || typeof backup.publicKey!=="string" || typeof backup.ciphertext!=="string" || typeof backup.iv!=="string" || typeof backup.salt!=="string") fail("A valid password-encrypted private-key backup is required.",400);
    const serialized=JSON.stringify(backup); if(serialized.length>20000) fail("Key backup payload is too large.",413);
    const r=await db.prepare("UPDATE users SET private_key_backup=COALESCE(private_key_backup,?) WHERE user_id=? AND public_key=?").bind(serialized,user.sub,backup.publicKey).run();
    if(!r.meta || !r.meta.changes) {
      const current=await db.prepare("SELECT private_key_backup FROM users WHERE user_id=? AND public_key=?").bind(user.sub,backup.publicKey).first();
      if(!current) fail("Backup public key does not match this account's registered public key.",409);
      return json({saved:true,alreadySaved:true},200);
    }
    return json({saved:true,alreadySaved:false},202);
  }
  if(path==="/v1/users" && method==="GET") {
    const q=(url.searchParams.get("q") || "").trim();
    if(q && !/^\d{1,7}$/.test(q)) fail("Search users by numeric ID only.",400);
    const rows=await db.prepare("SELECT user_id AS userId,display_name AS displayName,public_key AS publicKey FROM users WHERE user_id<>? AND (?='' OR user_id LIKE ?) ORDER BY user_id LIMIT 5000").bind(user.sub,q,q+"%").all();
    return json({users:rows.results || []});
  }
  let m=path.match(/^\/v1\/users\/(\d{7})\/public-key$/);
  if(m && method==="GET") {
    const row=await db.prepare("SELECT public_key AS publicKey FROM users WHERE user_id=?").bind(m[1]).first();
    if(!row) fail("Contact not found.",404); return json(row);
  }
  if(path==="/v1/users/public-keys" && method==="POST") {
    const b=await bodyJson(req), ids=[...new Set((Array.isArray(b.userIds)?b.userIds:[]).map(String))];
    if(!ids.length || ids.length>5000 || ids.some(x=>!validId(x))) fail("Provide between 1 and 5000 valid 7-digit user IDs.",400);
    const marks=ids.map(()=>"?").join(",");
    const rows=await db.prepare("SELECT user_id AS userId,public_key AS publicKey FROM users WHERE user_id IN ("+marks+")").bind(...ids).all();
    return json({publicKeys:rows.results || []});
  }
  if(path==="/v1/admin/drive/connect" && method==="POST") {
    if(user.role!=="ADMIN") fail("Administrator access required.",403);
    const c=googleConfig(env), state=b64u(crypto.getRandomValues(new Uint8Array(32)));
    await db.prepare("INSERT INTO drive_oauth_states(state,admin_user,expires_at) VALUES(?,?,?)").bind(state,user.sub,new Date(Date.now()+30*60*1000).toISOString()).run();
    const authUrl=new URL("https://accounts.google.com/o/oauth2/v2/auth");
    authUrl.search=new URLSearchParams({client_id:c.clientId,redirect_uri:c.redirect,response_type:"code",access_type:"offline",prompt:"consent select_account",include_granted_scopes:"true",scope:"https://www.googleapis.com/auth/drive.file",state}).toString();
    return json({authorizationUrl:authUrl.toString()});
  }
  if(path==="/v1/drive/oauth/callback" && method==="GET") return driveCallback(req,env,db);
  if(path==="/v1/admin/drive/status" && method==="GET") {
    if(user.role!=="ADMIN") fail("Administrator access required.",403);
    const stored=!!(await setting(db,"drive_refresh_token_enc"));
    let connected=false, error="";
    if(stored) {
      try {
        const token=await driveAccessToken(db,env);
        const r=await fetch("https://www.googleapis.com/drive/v3/about?fields=user",{headers:{Authorization:"Bearer "+token}});
        const data=await r.json().catch(()=>({}));
        connected=r.ok;
        if(!r.ok) error=googleApiFailure("Google Drive account check",r,data);
      } catch(e) { error=String(e && e.message || "Google Drive connection check failed.").slice(0,240); }
    }
    let oauthConfigured=false, callbackUri="";
    try { const c=googleConfig(env); oauthConfigured=true; callbackUri=c.redirect; }
    catch(e) { if(!error) error=String(e && e.message || "Google Drive OAuth configuration is incomplete.").slice(0,240); }
    if(!stored && !error) error="Google Drive is not connected. Connect the administrator Google account.";
    return json({connected,tokenStored:stored,oauthConfigured,callbackUri,error,connectedAt:await setting(db,"drive_connected_at")});
  }
  if(path==="/v1/admin/drive/disconnect" && method==="POST") {
    if(user.role!=="ADMIN") fail("Administrator access required.",403);
    await db.prepare("DELETE FROM app_settings WHERE key IN ('drive_refresh_token_enc','drive_folder_id','drive_connected_at')").run();
    return json({connected:false});
  }
  if(path==="/v1/channels" && method==="POST") {
    if(user.role==="ADMIN" || user.sub==="admin") fail("Administrator accounts cannot create user channels.",403);
    await requireFeature("channels");
    const b=await bodyJson(req), name=String(b.name || "").trim(), description=String(b.description || "").trim().slice(0,500), icon=String(b.icon || "📢").slice(0,12);
    if(name.length<2 || name.length>48) fail("Channel name must be 2–48 characters.",400);
    const channelId=randomId();
    await db.batch([
      db.prepare("INSERT INTO channels(channel_id,owner_id,name,description,icon) VALUES(?,?,?,?,?)").bind(channelId,user.sub,name,description,icon),
      db.prepare("INSERT INTO channel_members(channel_id,user_id,role) VALUES(?,?,'OWNER')").bind(channelId,user.sub)
    ]);
    return json({channel:{channelId,name,description,icon,role:"OWNER",createdAt:new Date().toISOString()}},201);
  }
  if(path==="/v1/channels" && method==="GET") {
    await requireFeature("channels");
    const rows=await db.prepare("SELECT c.channel_id AS channelId,c.name,c.description,c.icon,c.created_at AS createdAt,cm.role,CASE WHEN c.owner_id=? THEN 'Owner' WHEN EXISTS(SELECT 1 FROM channel_leadership cl WHERE cl.channel_id=c.channel_id AND cl.user_id=? AND cl.leadership_role='LEADER' AND cl.active=1) THEN 'Leader' WHEN EXISTS(SELECT 1 FROM channel_leadership cl WHERE cl.channel_id=c.channel_id AND cl.user_id=? AND cl.leadership_role='MINI_LEADER' AND cl.active=1) THEN 'Mini Leader' ELSE 'Member' END AS displayRole,(SELECT COUNT(*) FROM channel_members countm WHERE countm.channel_id=c.channel_id) AS memberCount,COALESCE((SELECT cs.member_ids_visibility FROM channel_settings cs WHERE cs.channel_id=c.channel_id),'HIDDEN') AS memberIdsVisibility FROM channels c JOIN channel_members cm ON cm.channel_id=c.channel_id WHERE cm.user_id=? ORDER BY c.created_at DESC").bind(user.sub,user.sub,user.sub,user.sub).all();
    return json({channels:rows.results || []});
  }
  let channelRecipientKeysMatch=path.match(/^\/v1\/channels\/([^/]+)\/recipient-keys$/);
  if(channelRecipientKeysMatch && method==="GET") {
    const channelId=decodeURIComponent(channelRecipientKeysMatch[1]);
    if(!(await db.prepare("SELECT 1 AS yes FROM channel_members WHERE channel_id=? AND user_id=?").bind(channelId,user.sub).first())) fail("Channel membership required.",403);
    const rows=await db.prepare("SELECT u.public_key AS publicKey FROM channel_members cm JOIN users u ON u.user_id=cm.user_id WHERE cm.channel_id=? AND u.public_key IS NOT NULL ORDER BY cm.joined_at").bind(channelId).all();
    return json({publicKeys:(rows.results||[]).map(row=>row.publicKey).filter(Boolean),memberCount:(rows.results||[]).length});
  }
  let channelMembersMatch=path.match(/^\/v1\/channels\/([^/]+)\/members$/);
  if(channelMembersMatch && method==="GET") {
    const channelId=decodeURIComponent(channelMembersMatch[1]);
    const channel=await db.prepare("SELECT owner_id AS ownerId FROM channels WHERE channel_id=?").bind(channelId).first();
    if(!channel) fail("Channel not found.",404);
    if(!(await db.prepare("SELECT 1 AS yes FROM channel_members WHERE channel_id=? AND user_id=?").bind(channelId,user.sub).first())) fail("Channel membership required.",403);
    const setting=await db.prepare("SELECT member_ids_visibility AS visibility FROM channel_settings WHERE channel_id=?").bind(channelId).first();
    const canSeeIds=channel.ownerId!==user.sub && setting?.visibility==="SHOW";
    const count=await db.prepare("SELECT COUNT(*) AS total FROM channel_members WHERE channel_id=?").bind(channelId).first();
    if(!canSeeIds) return json({members:[],memberCount:Number(count?.total||0),memberIdsHidden:true,visibility:setting?.visibility||"HIDDEN"});
    const rows=await db.prepare("SELECT cm.user_id AS userId,u.public_key AS publicKey,cm.role FROM channel_members cm JOIN users u ON u.user_id=cm.user_id WHERE cm.channel_id=? ORDER BY cm.joined_at").bind(channelId).all();
    return json({members:rows.results || [],memberCount:Number(count?.total||0),memberIdsHidden:false,visibility:"SHOW"});
  }
  let channelLeadershipMatch=path.match(/^\/v1\/channels\/([^/]+)\/leadership$/);
  let channelLeadersMatch=path.match(/^\/v1\/channels\/([^/]+)\/leaders$/);
  let channelMiniLeadersMatch=path.match(/^\/v1\/channels\/([^/]+)\/mini-leaders$/);
  let channelTransferMatch=path.match(/^\/v1\/channels\/([^/]+)\/transfer-ownership$/);
  const governanceChannelId=channelLeadershipMatch||channelLeadersMatch||channelMiniLeadersMatch||channelTransferMatch
    ? decodeURIComponent((channelLeadershipMatch||channelLeadersMatch||channelMiniLeadersMatch||channelTransferMatch)[1]) : "";
  if(governanceChannelId) {
    const channel=await db.prepare("SELECT owner_id AS ownerId FROM channels WHERE channel_id=?").bind(governanceChannelId).first();
    if(!channel) fail("Channel not found.",404);
    if(!(await db.prepare("SELECT 1 AS yes FROM channel_members WHERE channel_id=? AND user_id=?").bind(governanceChannelId,user.sub).first())) fail("Channel membership required.",403);
    const owner=user.sub===channel.ownerId;
    const currentLeadership=await db.prepare("SELECT leadership_role AS role,parent_leader_id AS parentLeaderId FROM channel_leadership WHERE channel_id=? AND user_id=? AND active=1").bind(governanceChannelId,user.sub).first();
    if(channelLeadershipMatch && method==="GET") {
      const rows=await db.prepare("SELECT u.display_name AS displayName,cl.leadership_role AS role,COALESCE(parent.display_name,'') AS parentLeaderName,(SELECT COUNT(*) FROM channel_leadership mini WHERE mini.channel_id=cl.channel_id AND mini.parent_leader_id=cl.user_id AND mini.leadership_role='MINI_LEADER' AND mini.active=1) AS miniLeaderCount FROM channel_leadership cl JOIN users u ON u.user_id=cl.user_id LEFT JOIN users parent ON parent.user_id=cl.parent_leader_id WHERE cl.channel_id=? AND cl.active=1 ORDER BY cl.leadership_role,u.display_name").bind(governanceChannelId).all();
      return json({leadership:(rows.results||[]).map(x=>({displayName:x.displayName,role:x.role,parentLeaderName:x.parentLeaderName,miniLeaderCount:Number(x.miniLeaderCount||0)}))});
    }
    if(channelLeadersMatch && method==="PATCH") {
      if(!owner) fail("Only the channel Owner can appoint or replace Leaders.",403);
      const b=await bodyJson(req), ids=[...new Set((Array.isArray(b.leaderIds)?b.leaderIds:[]).map(String))];
      if(![2,4].includes(ids.length)||ids.some(id=>!validId(id))||ids.includes(channel.ownerId)) fail("The saved Leader roster must contain exactly 2 or 4 distinct non-Owner members.",400);
      const marks=ids.map(()=>"?").join(",");
      const found=await db.prepare("SELECT user_id FROM channel_members WHERE channel_id=? AND user_id IN ("+marks+")").bind(governanceChannelId,...ids).all();
      if((found.results||[]).length!==ids.length) fail("Every selected Leader must already be a channel member.",409);
      const statements=[
        db.prepare("UPDATE channel_leadership SET active=0,updated_at=CURRENT_TIMESTAMP WHERE channel_id=? AND leadership_role='MINI_LEADER' AND (parent_leader_id NOT IN ("+marks+") OR user_id IN ("+marks+"))").bind(governanceChannelId,...ids,...ids),
        db.prepare("UPDATE channel_leadership SET active=0,updated_at=CURRENT_TIMESTAMP WHERE channel_id=? AND leadership_role='LEADER' AND user_id NOT IN ("+marks+")").bind(governanceChannelId,...ids),
        ...ids.map(id=>db.prepare("INSERT INTO channel_leadership(channel_id,user_id,leadership_role,parent_leader_id,active,appointed_by) VALUES(?,?,'LEADER',NULL,1,?) ON CONFLICT(channel_id,user_id) DO UPDATE SET leadership_role='LEADER',parent_leader_id=NULL,active=1,appointed_by=excluded.appointed_by,updated_at=CURRENT_TIMESTAMP").bind(governanceChannelId,id,user.sub)),
      ];
      await db.batch(statements);
      await audit(db,user.sub,"channel_leader_roster_updated",governanceChannelId,"Saved a valid two-or-four Leader roster","channel-governance");
      return json({saved:true,leaderCount:ids.length,allowedCounts:[2,4]});
    }
    if(channelMiniLeadersMatch && method==="PATCH") {
      const b=await bodyJson(req);
      const parentId=owner?String(b.leaderId||""):user.sub;
      if(!owner && currentLeadership?.role!=="LEADER") fail("Only a Leader can manage their own Mini Leaders.",403);
      if(!validId(parentId)) fail("A valid Leader reference is required.",400);
      const parent=await db.prepare("SELECT 1 AS yes FROM channel_leadership WHERE channel_id=? AND user_id=? AND leadership_role='LEADER' AND active=1").bind(governanceChannelId,parentId).first();
      if(!parent) fail("Selected parent is not an active Leader in this channel.",409);
      const ids=[...new Set((Array.isArray(b.userIds)?b.userIds:[]).map(String))];
      if(ids.length>2||ids.some(id=>!validId(id)||id===channel.ownerId||id===parentId)) fail("A Leader may have at most two distinct Mini Leaders.",400);
      if(ids.length) {
        const marks=ids.map(()=>"?").join(",");
        if(!owner) {
           const foreignMiniLeaders=await db.prepare("SELECT COUNT(*) AS total FROM channel_leadership WHERE channel_id=? AND user_id IN ("+marks+") AND leadership_role='MINI_LEADER' AND active=1 AND parent_leader_id<>?").bind(governanceChannelId,...ids,parentId).first();
           if(Number(foreignMiniLeaders?.total||0)>0) fail("A Leader cannot take over another Leader's Mini Leaders.",403);
         }
         const found=await db.prepare("SELECT user_id FROM channel_members WHERE channel_id=? AND user_id IN ("+marks+")").bind(governanceChannelId,...ids).all();
        if((found.results||[]).length!==ids.length) fail("Every Mini Leader must already be a channel member.",409);
        const alreadyLeader=await db.prepare("SELECT COUNT(*) AS total FROM channel_leadership WHERE channel_id=? AND user_id IN ("+marks+") AND leadership_role='LEADER' AND active=1").bind(governanceChannelId,...ids).first();
        if(Number(alreadyLeader?.total||0)>0) fail("An active Leader cannot also be a Mini Leader.",409);
      }
      const statements=[
        db.prepare("UPDATE channel_leadership SET active=0,updated_at=CURRENT_TIMESTAMP WHERE channel_id=? AND leadership_role='MINI_LEADER' AND parent_leader_id=? AND user_id NOT IN ("+(ids.length?ids.map(()=>"?").join(","):"SELECT ''")+")").bind(governanceChannelId,parentId,...ids),
        ...ids.map(id=>db.prepare("INSERT INTO channel_leadership(channel_id,user_id,leadership_role,parent_leader_id,active,appointed_by) VALUES(?,?,'MINI_LEADER',?,1,?) ON CONFLICT(channel_id,user_id) DO UPDATE SET leadership_role='MINI_LEADER',parent_leader_id=excluded.parent_leader_id,active=1,appointed_by=excluded.appointed_by,updated_at=CURRENT_TIMESTAMP").bind(governanceChannelId,id,parentId,user.sub))
      ];
      await db.batch(statements);
      await audit(db,user.sub,"channel_mini_leaders_updated",governanceChannelId,"Updated Mini Leader assignments for one Leader","channel-governance");
      return json({saved:true,miniLeaderCount:ids.length,maximum:2});
    }
    if(channelTransferMatch && method==="POST") {
      if(!owner) fail("Only the current Owner can transfer channel ownership.",403);
      const b=await bodyJson(req), newOwnerId=String(b.newOwnerId||"");
      if(!validId(newOwnerId)||newOwnerId===user.sub) fail("Select a different valid channel member.",400);
      if(!(await db.prepare("SELECT 1 AS yes FROM channel_members WHERE channel_id=? AND user_id=?").bind(governanceChannelId,newOwnerId).first())) fail("New Owner must already be a channel member.",409);
      if(await db.prepare("SELECT 1 AS yes FROM channel_leadership WHERE channel_id=? AND user_id=? AND active=1").bind(governanceChannelId,newOwnerId).first()) fail("Remove the selected member from channel leadership before transferring ownership.",409);
      const transferResults=await db.batch([
        db.prepare("UPDATE channels SET owner_id=?,updated_at=CURRENT_TIMESTAMP WHERE channel_id=? AND owner_id=?").bind(newOwnerId,governanceChannelId,user.sub),
        db.prepare("UPDATE channel_members SET role='SUBSCRIBER' WHERE channel_id=? AND user_id=? AND EXISTS(SELECT 1 FROM channels WHERE channel_id=? AND owner_id=?)").bind(governanceChannelId,user.sub,governanceChannelId,newOwnerId),
        db.prepare("UPDATE channel_members SET role='OWNER' WHERE channel_id=? AND user_id=? AND EXISTS(SELECT 1 FROM channels WHERE channel_id=? AND owner_id=?)").bind(governanceChannelId,newOwnerId,governanceChannelId,newOwnerId)
      ]);
      if(Number(transferResults?.[0]?.meta?.changes||0)!==1) fail("Channel ownership changed before this transfer completed. Refresh and try again.",409);
      await audit(db,user.sub,"channel_ownership_transferred",governanceChannelId,"Transferred ownership; former Owner demoted to ordinary member","channel-governance");
      return json({transferred:true,formerOwnerRole:"Member",newOwnerRole:"Owner"});
    }
  }
  let channelVisibilityMatch=path.match(/^\/v1\/channels\/([^/]+)\/member-visibility$/);
  if(channelVisibilityMatch && method==="PATCH") {
    const channelId=decodeURIComponent(channelVisibilityMatch[1]);
    const channel=await db.prepare("SELECT owner_id AS ownerId FROM channels WHERE channel_id=?").bind(channelId).first();
    if(!channel) fail("Channel not found.",404);
    if(channel.ownerId!==user.sub) fail("Only this channel's Owner can change member visibility.",403);
    const b=await bodyJson(req), visibility=String(b.visibility||"").toUpperCase();
    if(!["SHOW","HIDDEN"].includes(visibility)) fail("Visibility must be SHOW or HIDDEN.",400);
    await db.prepare("INSERT INTO channel_settings(channel_id,member_ids_visibility,updated_by,updated_at) VALUES(?,?,?,CURRENT_TIMESTAMP) ON CONFLICT(channel_id) DO UPDATE SET member_ids_visibility=excluded.member_ids_visibility,updated_by=excluded.updated_by,updated_at=CURRENT_TIMESTAMP").bind(channelId,visibility,user.sub).run();
    await audit(db,user.sub,"channel_member_visibility_changed",channelId,"Changed channel member-ID visibility to "+visibility,"channel-privacy");
    return json({saved:true,visibility,ownerMemberIdsRemainHidden:true});
  }
  let channelLeaveMatch=path.match(/^\/v1\/channels\/([^/]+)\/leave$/);
  if(channelLeaveMatch && method==="POST") {
    const channelId=decodeURIComponent(channelLeaveMatch[1]);
    const channel=await db.prepare("SELECT owner_id AS ownerId FROM channels WHERE channel_id=?").bind(channelId).first();
    if(!channel) fail("Channel not found.",404);
    if(channel.ownerId===user.sub) fail("Transfer channel ownership before leaving your own channel.",409);
    const membership=await db.prepare("SELECT 1 AS yes FROM channel_members WHERE channel_id=? AND user_id=?").bind(channelId,user.sub).first();
    if(!membership) fail("Channel membership required.",403);
    const leadership=await db.prepare("SELECT leadership_role AS role FROM channel_leadership WHERE channel_id=? AND user_id=? AND active=1").bind(channelId,user.sub).first();
    if(leadership?.role==="LEADER") fail("The Owner must replace this Leader or reduce the active Leader configuration to two before this Leader can leave.",409);
    await db.batch([
      db.prepare("DELETE FROM channel_leadership WHERE channel_id=? AND user_id=?").bind(channelId,user.sub),
      db.prepare("DELETE FROM channel_members WHERE channel_id=? AND user_id=?").bind(channelId,user.sub),
      db.prepare("INSERT INTO membership_leave_audit(audit_id,scope,resource_id,user_ref,event_type,expires_at) VALUES(?,'CHANNEL',?,?,'MEMBER_LEFT',datetime('now','+90 days'))").bind(randomId(),channelId,user.sub)
    ]);
    await audit(db,user.sub,"channel_member_left",channelId,"Removed active membership; minimal 90-day leave audit created","channel-governance");
    return json({left:true,channelId});
  }
  let channelMediaUploadMatch=path.match(/^\/v1\/channels\/([^/]+)\/media$/);
  if(channelMediaUploadMatch && method==="POST") {
    await requireFeature("channels");
    await requireFeature("files_attachments");
    const channelId=decodeURIComponent(channelMediaUploadMatch[1]);
    const membership=await db.prepare("SELECT role FROM channel_members WHERE channel_id=? AND user_id=?").bind(channelId,user.sub).first();
    if(!membership) fail("Subscribe to this channel first.",403);
    if(!["OWNER","ADMIN"].includes(membership.role)) fail("Only channel owners and admins can publish media.",403);
    const mime=String(req.headers.get("X-File-Mime-Type")||"").toLowerCase().slice(0,120);
    const isImage=mime.startsWith("image/"), isVideo=mime.startsWith("video/");
    if(!isImage && !isVideo) fail("Channel media must be an image or video.",415);
    if(isVideo) await requireFeature("videos_send");
    const bytes=new Uint8Array(await req.arrayBuffer());
    if(!bytes.length || bytes.length>MAX_ATTACHMENT) fail("Encrypted channel media must be between 1 byte and 35 MB.",413);
    let envelope;
    try { envelope=JSON.parse(fromUtf8(bytes)); } catch { fail("Encrypted channel media envelope is invalid.",400); }
    if(!envelope || typeof envelope.ciphertext!=="string" || typeof envelope.iv!=="string" || !envelope.wrappedKeys || typeof envelope.wrappedKeys!=="object") fail("Encrypted channel media envelope is incomplete.",400);
    const originalSize=Number(req.headers.get("X-File-Original-Size")||0);
    if(!Number.isSafeInteger(originalSize) || originalSize<1 || originalSize>25*1024*1024) fail("Original channel media must be 1 byte to 25 MB.",413);
    const name=cleanName(req.headers.get("X-File-Name"));
    const file=await driveWrite(db,env,user.sub+"-"+Date.now()+"-"+name+".enc",bytes,"application/octet-stream");
    const postId=randomId();
    await db.prepare("INSERT INTO channel_posts(post_id,channel_id,author_id,envelope_json,drive_file_id,mime_type,original_name) VALUES(?,?,?,'{}',?,?,?)")
      .bind(postId,channelId,user.sub,file.id,mime,name).run();
    return json({postId,channelId,mimeType:mime,originalName:name,createdAt:new Date().toISOString()},201);
  }
  let channelMediaDownloadMatch=path.match(/^\/v1\/channels\/([^/]+)\/media\/([^/]+)$/);
  if(channelMediaDownloadMatch && method==="GET") {
    const channelId=decodeURIComponent(channelMediaDownloadMatch[1]), postId=decodeURIComponent(channelMediaDownloadMatch[2]);
    const membership=await db.prepare("SELECT 1 AS yes FROM channel_members WHERE channel_id=? AND user_id=?").bind(channelId,user.sub).first();
    if(!membership) fail("Channel membership required.",403);
    const row=await db.prepare("SELECT drive_file_id AS driveFileId FROM channel_posts WHERE post_id=? AND channel_id=? AND drive_file_id IS NOT NULL AND deleted_at IS NULL").bind(postId,channelId).first();
    if(!row?.driveFileId) fail("Channel media not found.",404);
    const bytes=await driveRead(db,env,row.driveFileId);
    return new Response(bytes,{status:200,headers:{...CORS,"Content-Type":"application/octet-stream","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"}});
  }
  let channelMatch=path.match(/^\/v1\/channels\/([^/]+)\/(subscribe|posts)$/);
  if(channelMatch) {
    const channelId=decodeURIComponent(channelMatch[1]), action=channelMatch[2];
    const channel=await db.prepare("SELECT channel_id AS channelId,owner_id AS ownerId,name,description,icon,created_at AS createdAt FROM channels WHERE channel_id=?").bind(channelId).first();
    if(!channel) fail("Channel not found.",404);
    if(action==="subscribe" && method==="POST") {
      await requireFeature("channels");
      await db.prepare("INSERT INTO channel_members(channel_id,user_id,role) VALUES(?,?,'SUBSCRIBER') ON CONFLICT(channel_id,user_id) DO NOTHING").bind(channelId,user.sub).run();
      return json({subscribed:true,channelId});
    }
    const membership=await db.prepare("SELECT role FROM channel_members WHERE channel_id=? AND user_id=?").bind(channelId,user.sub).first();
    if(!membership) fail("Subscribe to this channel first.",403);
    if(action==="posts" && method==="GET") {
      const visibility=await db.prepare("SELECT member_ids_visibility AS visibility FROM channel_settings WHERE channel_id=?").bind(channelId).first();
      const showAuthorIds=channel.ownerId!==user.sub && visibility?.visibility==="SHOW";
      const rows=await db.prepare("SELECT post_id AS postId,author_id AS authorId,envelope_json AS envelopeJson,drive_file_id AS driveFileId,mime_type AS mimeType,original_name AS originalName,created_at AS createdAt FROM channel_posts WHERE channel_id=? AND deleted_at IS NULL ORDER BY created_at DESC LIMIT 100").bind(channelId).all();
      const publicChannel={channelId:channel.channelId,name:channel.name,description:channel.description,icon:channel.icon,createdAt:channel.createdAt};
       return json({channel:publicChannel,posts:(rows.results || []).reverse().map(x=>({postId:x.postId,...(showAuthorIds?{authorId:x.authorId}:{}),envelope:x.driveFileId?null:JSON.parse(x.envelopeJson),mediaAttachment:!!x.driveFileId,mimeType:x.mimeType||"",originalName:x.originalName||"",createdAt:x.createdAt}))});
    }
    if(action==="posts" && method==="POST") {
      if(!["OWNER","ADMIN"].includes(membership.role)) fail("Only channel owners and admins can publish.",403);
      const b=await bodyJson(req), envelope=b.envelope;
      if(!envelope || typeof envelope!=="object" || typeof envelope.ciphertext!=="string" || typeof envelope.iv!=="string") fail("Encrypted channel post envelope is incomplete.",400);
      const postId=randomId();
      await db.prepare("INSERT INTO channel_posts(post_id,channel_id,author_id,envelope_json) VALUES(?,?,?,?)").bind(postId,channelId,user.sub,JSON.stringify(envelope)).run();
      return json({post:{postId,channelId,authorId:user.sub,envelope,createdAt:new Date().toISOString()}},201);
    }
  }
  let groupAdminMatch=path.match(/^\/v1\/groups\/([^/]+)\/(admins|members|details|invite-link|photo)$/);
  let groupMessageMatch=path.match(/^\/v1\/groups\/([^/]+)\/messages\/([^/]+)$/);
  const groupIdFromRoute=groupAdminMatch ? decodeURIComponent(groupAdminMatch[1]) : (groupMessageMatch ? decodeURIComponent(groupMessageMatch[1]) : "");
  if(groupIdFromRoute) {
    const group=await db.prepare("SELECT c.chat_id AS chatId,COALESCE(meta.chat_type,'GROUP') AS chatType FROM chats c LEFT JOIN chat_metadata meta ON meta.chat_id=c.chat_id WHERE c.chat_id=?").bind(groupIdFromRoute).first();
    if(!group) fail("Group not found.",404);
    if(group.chatType!=="GROUP") fail("This endpoint is only available for groups.",400);
    if(!(await isMember(db,groupIdFromRoute,user.sub))) fail("Group membership required.",403);
    const isGroupAdmin=!!(await db.prepare("SELECT 1 AS yes FROM group_admins WHERE chat_id=? AND user_id=?").bind(groupIdFromRoute,user.sub).first());
    if(groupMessageMatch && method==="DELETE") {
      if(!isGroupAdmin) fail("Group Admin permission required.",403);
      const messageId=decodeURIComponent(groupMessageMatch[2]);
      const target=await db.prepare("SELECT message_id AS messageId FROM messages WHERE message_id=? AND chat_id=? AND deleted_at IS NULL").bind(messageId,groupIdFromRoute).first();
      if(!target) fail("Message not found.",404);
      await db.prepare("UPDATE messages SET deleted_at=CURRENT_TIMESTAMP WHERE message_id=? AND chat_id=? AND deleted_at IS NULL").bind(messageId,groupIdFromRoute).run();
      await audit(db,user.sub,"group_message_moderated",messageId,"Group Admin deleted a group message","group-moderation");
      await emit(db,(await chatMembers(db,groupIdFromRoute)).filter(id=>id!==user.sub),{type:"message_deleted",chatId:groupIdFromRoute,messageId,moderatedBy:user.sub});
      return json({deleted:true,messageId});
    }
    if(groupAdminMatch) {
      const action=groupAdminMatch[2];
      if(action==="admins" && method==="GET") {
        const rows=await db.prepare("SELECT ga.user_id AS userId,ga.appointed_by AS appointedBy,ga.appointed_at AS appointedAt FROM group_admins ga WHERE ga.chat_id=? ORDER BY ga.appointed_at").bind(groupIdFromRoute).all();
        return json({admins:rows.results||[]});
      }
      if(action==="admins" && (method==="POST" || method==="DELETE")) {
        if(!isGroupAdmin) fail("Only a Group Admin can manage Group Admins.",403);
        const b=await bodyJson(req), targetId=String(b.userId||"");
        if(!validId(targetId)) fail("A valid 7-digit userId is required.",400);
        if(!(await isMember(db,groupIdFromRoute,targetId))) fail("The selected user must already be a group member.",409);
        if(method==="POST") {
          await db.prepare("INSERT OR IGNORE INTO group_admins(chat_id,user_id,appointed_by) VALUES(?,?,?)").bind(groupIdFromRoute,targetId,user.sub).run();
          await audit(db,user.sub,"group_admin_appointed",targetId,"Appointed a group member as Group Admin","group-governance");
          return json({updated:true,userId:targetId,role:"Group Admin"});
        }
        const count=await db.prepare("SELECT COUNT(*) AS total FROM group_admins WHERE chat_id=?").bind(groupIdFromRoute).first();
        if(Number(count?.total||0)<=1) fail("A group must keep at least one Group Admin.",409);
        await db.prepare("DELETE FROM group_admins WHERE chat_id=? AND user_id=?").bind(groupIdFromRoute,targetId).run();
        await audit(db,user.sub,"group_admin_removed",targetId,"Removed Group Admin role","group-governance");
        return json({updated:true,userId:targetId,role:"Member"});
      }
      if(action==="members" && method==="POST") {
        if(!isGroupAdmin) fail("Only a Group Admin can add group members.",403);
        const b=await bodyJson(req), ids=[...new Set((Array.isArray(b.userIds)?b.userIds:[]).map(String))];
        if(!ids.length||ids.length>20||ids.some(id=>!validId(id))) fail("Provide 1 to 20 valid 7-digit user IDs.",400);
        const marks=ids.map(()=>"?").join(",");
        const found=await db.prepare("SELECT user_id FROM users WHERE user_id IN ("+marks+")").bind(...ids).all();
        if((found.results||[]).length!==ids.length) fail("One or more selected users were not found.",404);
        await db.batch(ids.map(id=>db.prepare("INSERT OR IGNORE INTO chat_members(chat_id,user_id) VALUES(?,?)").bind(groupIdFromRoute,id)));
        await audit(db,user.sub,"group_members_added",groupIdFromRoute,"Added "+ids.length+" group member(s)","group-governance");
        await emit(db,ids,{type:"group_added",chatId:groupIdFromRoute,addedBy:user.sub});
        return json({added:true,userIds:ids});
      }
      if(action==="members" && method==="DELETE") {
        if(!isGroupAdmin) fail("Only a Group Admin can remove group members.",403);
        const b=await bodyJson(req), targetId=String(b.userId||"");
        if(!validId(targetId)||targetId===user.sub) fail("Select a valid different group member.",400);
        if(!(await isMember(db,groupIdFromRoute,targetId))) {
          return json({removed:false,alreadyRemoved:true,userId:targetId});
        }
        const targetAdmin=!!(await db.prepare("SELECT 1 AS yes FROM group_admins WHERE chat_id=? AND user_id=?").bind(groupIdFromRoute,targetId).first());
        if(targetAdmin) {
          const count=await db.prepare("SELECT COUNT(*) AS total FROM group_admins WHERE chat_id=?").bind(groupIdFromRoute).first();
          if(Number(count?.total||0)<=1) fail("A group must keep at least one Group Admin.",409);
        }
        await db.batch([
          db.prepare("DELETE FROM group_admins WHERE chat_id=? AND user_id=?").bind(groupIdFromRoute,targetId),
          db.prepare("DELETE FROM chat_members WHERE chat_id=? AND user_id=?").bind(groupIdFromRoute,targetId),
          db.prepare("INSERT INTO membership_leave_audit(audit_id,scope,resource_id,user_ref,event_type,expires_at) VALUES(?,'GROUP',?,?,'MEMBER_REMOVED',datetime('now','+90 days'))").bind(randomId(),groupIdFromRoute,targetId)
        ]);
        await audit(db,user.sub,"group_member_removed",targetId,"Removed group member; minimal 90-day leave audit created","group-governance");
        await emit(db,[targetId],{type:"group_removed",chatId:groupIdFromRoute,removedBy:user.sub});
        return json({removed:true,alreadyRemoved:false,userId:targetId});
      }
      if(action==="photo" && method==="GET") {
        const photo=await db.prepare("SELECT mime_type AS mimeType,image_data AS imageData,updated_at AS updatedAt FROM group_photos WHERE chat_id=?").bind(groupIdFromRoute).first();
        return json({photo:photo || null});
      }
      if(action==="photo" && method==="PUT") {
        if(!isGroupAdmin) fail("Only a Group Admin can change the group photo.",403);
        const b=await bodyJson(req), mimeType=String(b.mimeType || "").toLowerCase(), imageData=String(b.imageData || "");
        if(!["image/jpeg","image/png","image/webp"].includes(mimeType)) fail("Group photo must be JPEG, PNG or WebP.",400);
        let validated;
        try { validated=validateAiAttachment(mimeType,imageData,512*1024); }
        catch(e) { fail("Group photo is invalid or exceeds the 512 KB limit.",400); }
        await db.prepare("INSERT INTO group_photos(chat_id,mime_type,image_data,updated_by,updated_at) VALUES(?,?,?,?,CURRENT_TIMESTAMP) ON CONFLICT(chat_id) DO UPDATE SET mime_type=excluded.mime_type,image_data=excluded.image_data,updated_by=excluded.updated_by,updated_at=CURRENT_TIMESTAMP")
          .bind(groupIdFromRoute,validated.mimeType,validated.data,user.sub).run();
        await audit(db,user.sub,"group_photo_updated",groupIdFromRoute,"Updated validated group profile photo","group-governance");
        await emit(db,(await chatMembers(db,groupIdFromRoute)).filter(id=>id!==user.sub),{type:"group_photo_updated",chatId:groupIdFromRoute});
        return json({updated:true,mimeType:validated.mimeType,maximumBytes:512*1024});
      }
      if(action==="details" && method==="PATCH") {
        if(!isGroupAdmin) fail("Only a Group Admin can edit group details.",403);
        const b=await bodyJson(req), name=String(b.name||"").trim().slice(0,48), icon=String(b.icon||"").slice(0,12), description=String(b.description||"").trim().slice(0,500);
        if(!name) fail("Group name is required.",400);
        await db.prepare("UPDATE chat_metadata SET display_name=?,icon=?,description=? WHERE chat_id=? AND chat_type='GROUP'").bind(name,icon||"👥",description,groupIdFromRoute).run();
        await audit(db,user.sub,"group_details_updated",groupIdFromRoute,"Updated group name, icon, or description","group-governance");
        await emit(db,(await chatMembers(db,groupIdFromRoute)).filter(id=>id!==user.sub),{type:"group_details_updated",chatId:groupIdFromRoute,name,icon:icon||"👥",description});
        return json({updated:true,name,icon:icon||"👥",description});
      }
      if(action==="invite-link" && method==="POST") {
        if(!isGroupAdmin) fail("Only a Group Admin can manage the invite link.",403);
        const token=b64u(crypto.getRandomValues(new Uint8Array(32)));
        const digest=await crypto.subtle.digest("SHA-256",utf8(token));
        const tokenHash=b64u(digest), expiresAt=new Date(Date.now()+7*24*60*60*1000).toISOString();
        await db.batch([
          db.prepare("UPDATE group_invite_links SET revoked_at=CURRENT_TIMESTAMP WHERE chat_id=? AND revoked_at IS NULL").bind(groupIdFromRoute),
          db.prepare("INSERT INTO group_invite_links(invite_id,chat_id,token_hash,created_by,expires_at) VALUES(?,?,?,?,?)").bind(randomId(),groupIdFromRoute,tokenHash,user.sub,expiresAt)
        ]);
        await audit(db,user.sub,"group_invite_created",groupIdFromRoute,"Created a seven-day expiring group invite link","group-governance");
        return json({created:true,token,expiresAt,shareText:"Join my group using this seven-day invite token: "+token});
      }
      if(action==="invite-link" && method==="DELETE") {
        if(!isGroupAdmin) fail("Only a Group Admin can manage the invite link.",403);
        await db.prepare("UPDATE group_invite_links SET revoked_at=CURRENT_TIMESTAMP WHERE chat_id=? AND revoked_at IS NULL").bind(groupIdFromRoute).run();
        await audit(db,user.sub,"group_invite_revoked",groupIdFromRoute,"Revoked active group invite link","group-governance");
        return json({revoked:true});
      }
    }
  }
  let groupLeaveMatch=path.match(/^\/v1\/groups\/([^/]+)\/leave$/);
  if(groupLeaveMatch && method==="POST") {
    const groupId=decodeURIComponent(groupLeaveMatch[1]);
    const group=await db.prepare("SELECT c.chat_id AS chatId,COALESCE(meta.chat_type,'GROUP') AS chatType FROM chats c LEFT JOIN chat_metadata meta ON meta.chat_id=c.chat_id WHERE c.chat_id=?").bind(groupId).first();
    if(!group||group.chatType!=="GROUP") fail("Group not found.",404);
    if(!(await isMember(db,groupId,user.sub))) fail("Group membership required.",403);
    const admin=!!(await db.prepare("SELECT 1 AS yes FROM group_admins WHERE chat_id=? AND user_id=?").bind(groupId,user.sub).first());
    if(admin) {
      const count=await db.prepare("SELECT COUNT(*) AS total FROM group_admins WHERE chat_id=?").bind(groupId).first();
      if(Number(count?.total||0)<=1) fail("Appoint another Group Admin before leaving this group.",409);
    }
    await db.batch([
      db.prepare("DELETE FROM group_admins WHERE chat_id=? AND user_id=?").bind(groupId,user.sub),
      db.prepare("DELETE FROM chat_members WHERE chat_id=? AND user_id=?").bind(groupId,user.sub),
      db.prepare("INSERT INTO membership_leave_audit(audit_id,scope,resource_id,user_ref,event_type,expires_at) VALUES(?,'GROUP',?,?,'MEMBER_LEFT',datetime('now','+90 days'))").bind(randomId(),groupId,user.sub)
    ]);
    await audit(db,user.sub,"group_member_left",groupId,"Removed active membership; minimal 90-day leave audit created","group-governance");
    return json({left:true,chatId:groupId});
  }
  if(path==="/v1/group-invites/accept" && method==="POST") {
    const b=await bodyJson(req), token=String(b.token||"");
    if(token.length<32||token.length>128) fail("A valid group invite token is required.",400);
    const digest=await crypto.subtle.digest("SHA-256",utf8(token)), tokenHash=b64u(digest);
    const invite=await db.prepare("SELECT invite_id AS inviteId,chat_id AS chatId FROM group_invite_links WHERE token_hash=? AND revoked_at IS NULL AND datetime(expires_at)>CURRENT_TIMESTAMP").bind(tokenHash).first();
    if(!invite) fail("Group invite is invalid, expired, or revoked.",410);
    if(await isMember(db,invite.chatId,user.sub)) return json({joined:true,alreadyMember:true,chatId:invite.chatId});
    const joined=await db.prepare("INSERT OR IGNORE INTO chat_members(chat_id,user_id) SELECT chat_id,? FROM group_invite_links WHERE token_hash=? AND revoked_at IS NULL AND datetime(expires_at)>CURRENT_TIMESTAMP").bind(user.sub,tokenHash).run();
    if(Number(joined.meta?.changes||0)!==1) fail("Group invite was revoked or expired before it could be accepted.",410);
    await audit(db,user.sub,"group_invite_accepted",invite.chatId,"Joined group using a valid invite token","group-governance");
    return json({joined:true,chatId:invite.chatId});
  }
  if(path==="/v1/chat-settings" && method==="GET") {
    const chatId=String(url.searchParams.get("chatId") || "");
    if(!(await isMember(db,chatId,user.sub))) fail("Chat membership required.",403);
    const row=await db.prepare("SELECT settings.pinned,settings.muted_until AS mutedUntil,settings.locked,chats.disappearing_seconds AS disappearingSeconds FROM chats LEFT JOIN chat_user_settings settings ON settings.chat_id=chats.chat_id AND settings.user_id=? WHERE chats.chat_id=?").bind(user.sub,chatId).first();
    return json({chatId,pinned:!!row?.pinned,mutedUntil:row?.mutedUntil || null,locked:!!row?.locked,disappearingSeconds:Number(row?.disappearingSeconds || 0)});
  }
  if(path==="/v1/chat-settings" && method==="POST") {
    const b=await bodyJson(req), chatId=String(b.chatId || "");
    if(!(await isMember(db,chatId,user.sub))) fail("Chat membership required.",403);
    if(Object.prototype.hasOwnProperty.call(b,"pinned")) await requireFeature("chat_pin");
    if(Object.prototype.hasOwnProperty.call(b,"mutedUntil")) await requireFeature("chat_mute");
    if(Object.prototype.hasOwnProperty.call(b,"locked")) await requireFeature("chat_lock");
    if(Object.prototype.hasOwnProperty.call(b,"disappearingSeconds")) await requireFeature("chat_disappearing");
    const allowed=["pinned","mutedUntil","locked","disappearingSeconds"];
    if(!allowed.some(k=>Object.prototype.hasOwnProperty.call(b,k))) fail("No supported chat setting supplied.",400);
    const current=await db.prepare("SELECT settings.pinned,settings.muted_until AS mutedUntil,settings.locked,chats.disappearing_seconds AS disappearingSeconds FROM chats LEFT JOIN chat_user_settings settings ON settings.chat_id=chats.chat_id AND settings.user_id=? WHERE chats.chat_id=?").bind(user.sub,chatId).first();
    const next={pinned:current?.pinned || 0,mutedUntil:current?.mutedUntil || null,locked:current?.locked || 0,disappearingSeconds:current?.disappearingSeconds || 0};
    if(Object.prototype.hasOwnProperty.call(b,"pinned")) next.pinned=b.pinned?1:0;
    if(Object.prototype.hasOwnProperty.call(b,"mutedUntil")) next.mutedUntil=b.mutedUntil ? String(b.mutedUntil).slice(0,40) : null;
    if(Object.prototype.hasOwnProperty.call(b,"locked")) next.locked=b.locked?1:0;
    if(Object.prototype.hasOwnProperty.call(b,"disappearingSeconds")) {
      const seconds=Number(b.disappearingSeconds);
      if(![0,3600,86400,604800,2592000].includes(seconds)) fail("Unsupported disappearing-message duration.",400);
      next.disappearingSeconds=seconds;
    }
    await db.prepare("INSERT INTO chat_user_settings(chat_id,user_id,pinned,muted_until,locked,disappearing_seconds) VALUES(?,?,?,?,?,?) ON CONFLICT(chat_id,user_id) DO UPDATE SET pinned=excluded.pinned,muted_until=excluded.muted_until,locked=excluded.locked,updated_at=CURRENT_TIMESTAMP").bind(chatId,user.sub,next.pinned,next.mutedUntil,next.locked,next.disappearingSeconds).run();
    if(Object.prototype.hasOwnProperty.call(b,"disappearingSeconds")) await db.prepare("UPDATE chats SET disappearing_seconds=? WHERE chat_id=?").bind(next.disappearingSeconds,chatId).run();
    return json({chatId,pinned:!!next.pinned,mutedUntil:next.mutedUntil,locked:!!next.locked,disappearingSeconds:Number(next.disappearingSeconds || 0)});
  }
  if(path==="/v1/chat-presence" && method==="POST") {
    await requireFeature("chat_presence");
    const b=await bodyJson(req), chatId=String(b.chatId || "");
    if(!(await isMember(db,chatId,user.sub))) fail("Chat membership required.",403);
    const typing=b.typing===true;
    await db.prepare("INSERT INTO chat_presence(chat_id,user_id,typing_until,online_until,updated_at) VALUES(?,?,CASE WHEN ?=1 THEN datetime('now','+8 seconds') ELSE NULL END,datetime('now','+90 seconds'),CURRENT_TIMESTAMP) ON CONFLICT(chat_id,user_id) DO UPDATE SET typing_until=CASE WHEN ?=1 THEN datetime('now','+8 seconds') ELSE NULL END,online_until=datetime('now','+90 seconds'),updated_at=CURRENT_TIMESTAMP").bind(chatId,user.sub,typing?1:0,typing?1:0).run();
    if(typing) await emit(db,(await chatMembers(db,chatId)).filter(id=>id!==user.sub),{type:"typing",chatId,userId:user.sub,typing:true});
    return json({updated:true,typing});
  }
  if(path==="/v1/chat-presence" && method==="GET") {
    await requireFeature("chat_presence");
    const chatId=String(url.searchParams.get("chatId") || "");
    if(!(await isMember(db,chatId,user.sub))) fail("Chat membership required.",403);
    const rows=await db.prepare("SELECT user_id AS userId,typing_until AS typingUntil,online_until AS onlineUntil FROM chat_presence WHERE chat_id=? AND user_id<>? AND datetime(online_until)>CURRENT_TIMESTAMP").bind(chatId,user.sub).all();
    const active=rows.results || [];
    return json({onlineUserIds:active.map(x=>x.userId),typingUserIds:active.filter(x=>x.typingUntil && Date.parse(x.typingUntil.replace(" ","T")+"Z")>Date.now()).map(x=>x.userId)});
  }
  if(path==="/v1/contacts" && method==="GET") {
    const rows=await db.prepare("SELECT contact_id AS userId,display_name AS displayName,created_at AS createdAt FROM user_contacts WHERE owner_id=? ORDER BY display_name COLLATE NOCASE").bind(user.sub).all();
    return json({contacts:rows.results || []});
  }
  if(path==="/v1/contacts" && method==="POST") {
    const b=await bodyJson(req), target=String(b.targetUserId || ""), name=String(b.displayName || "").trim().slice(0,60);
    if(!validId(target) || target===user.sub || !name) fail("Valid VIP ID and contact name required.",400);
    if(!(await db.prepare("SELECT 1 AS yes FROM users WHERE user_id=?").bind(target).first())) fail("Contact account not found.",404);
    await db.prepare("INSERT INTO user_contacts(owner_id,contact_id,display_name) VALUES(?,?,?) ON CONFLICT(owner_id,contact_id) DO UPDATE SET display_name=excluded.display_name").bind(user.sub,target,name).run();
    return json({saved:true,targetUserId:target,displayName:name},201);
  }
  if(path==="/v1/chat-blocks" && method==="GET") {
    const rows=await db.prepare("SELECT b.blocked_user_id AS userId,u.display_name AS displayName,b.created_at AS createdAt FROM blocked_users b LEFT JOIN users u ON u.user_id=b.blocked_user_id WHERE b.blocker_id=? ORDER BY b.created_at DESC").bind(user.sub).all();
    return json({blockedUsers:rows.results || []});
  }
  if(path==="/v1/chat-blocks" && method==="POST") {
    await requireFeature("chat_blocking");
    const b=await bodyJson(req), target=String(b.targetUserId || ""), chatId=String(b.chatId || "");
    if(!validId(target) || target===user.sub) fail("Valid contact ID required.",400);
    if(chatId && (!(await isMember(db,chatId,user.sub)) || !(await isMember(db,chatId,target)))) fail("Both users must belong to this chat.",403);
    if(!(await db.prepare("SELECT 1 AS yes FROM users WHERE user_id=?").bind(target).first())) fail("Contact not found.",404);
    await db.prepare("INSERT INTO blocked_users(blocker_id,blocked_user_id) VALUES(?,?) ON CONFLICT(blocker_id,blocked_user_id) DO NOTHING").bind(user.sub,target).run();
    return json({blocked:true,targetUserId:target});
  }
  let unblockMatch=path.match(/^\/v1\/chat-blocks\/(\d{7})$/);
  if(unblockMatch && method==="DELETE") {
    await db.prepare("DELETE FROM blocked_users WHERE blocker_id=? AND blocked_user_id=?").bind(user.sub,unblockMatch[1]).run();
    return json({blocked:false,targetUserId:unblockMatch[1]});
  }
  if(path==="/v1/chat-reports" && method==="POST") {
    await requireFeature("chat_reports");
    const b=await bodyJson(req), target=String(b.targetUserId || ""), chatId=String(b.chatId || ""), reason=String(b.reason || "").trim().slice(0,500);
    if(!validId(target) || target===user.sub || reason.length<3) fail("Valid target and report reason required.",400);
    if(chatId && (!(await isMember(db,chatId,user.sub)) || !(await isMember(db,chatId,target)))) fail("Both users must belong to this chat.",403);
    if(!(await db.prepare("SELECT 1 AS yes FROM users WHERE user_id=?").bind(target).first())) fail("Contact not found.",404);
    const reportId=randomId();
    await db.prepare("INSERT INTO chat_reports(report_id,reporter_id,target_user_id,chat_id,reason) VALUES(?,?,?,?,?)").bind(reportId,user.sub,target,chatId || null,reason).run();
    await audit(db,user.sub,"chat_user_reported",target,"User submitted a report","chat-safety");
    return json({reported:true,reportId},201);
  }
  let chatReadMatch=path.match(/^\/v1\/chats\/([^/]+)\/read$/);
  if(chatReadMatch && method==="POST") {
    await requireFeature("chat_read_receipts");
    const chatId=decodeURIComponent(chatReadMatch[1]);
    if(!(await isMember(db,chatId,user.sub))) fail("Chat membership required.",403);
    await db.prepare("UPDATE message_user_states SET read_at=COALESCE(read_at,CURRENT_TIMESTAMP) WHERE user_id=? AND message_id IN (SELECT message_id FROM messages WHERE chat_id=? AND author_id<>? AND deleted_at IS NULL)").bind(user.sub,chatId,user.sub).run();
    await db.prepare("INSERT OR IGNORE INTO message_user_states(message_id,user_id,read_at) SELECT message_id,?,CURRENT_TIMESTAMP FROM messages WHERE chat_id=? AND author_id<>? AND deleted_at IS NULL").bind(user.sub,chatId,user.sub).run();
    const authors=await db.prepare("SELECT DISTINCT author_id AS authorId FROM messages WHERE chat_id=? AND author_id<>? AND deleted_at IS NULL").bind(chatId,user.sub).all();
    await emit(db,(authors.results || []).map(x=>x.authorId),{type:"chat_read",chatId,readerId:user.sub});
    return json({read:true,chatId});
  }
  m=path.match(/^\/v1\/messages\/([^/]+)\/delivered$/);
  if(m && method==="POST") {
    const messageId=decodeURIComponent(m[1]);
    const row=await db.prepare("SELECT message_id AS messageId,chat_id AS chatId,author_id AS authorId FROM messages WHERE message_id=? AND deleted_at IS NULL").bind(messageId).first();
    if(!row || !(await isMember(db,row.chatId,user.sub))) fail("Message not found.",404);
    await assertRoomActive(row.chatId);
    if(row.authorId===user.sub) fail("Sender cannot acknowledge their own message.",400);
    await db.prepare("INSERT INTO message_user_states(message_id,user_id,delivered_at) VALUES(?,?,CURRENT_TIMESTAMP) ON CONFLICT(message_id,user_id) DO UPDATE SET delivered_at=COALESCE(delivered_at,CURRENT_TIMESTAMP) WHERE message_user_states.delivered_at IS NULL").bind(messageId,user.sub).run();
    await emit(db,[row.authorId],{type:"message_delivered",chatId:row.chatId,messageId,recipientId:user.sub});
    return json({messageId,delivered:true});
  }
  if(path==="/v1/messages/state" && method==="POST") {
    const b=await bodyJson(req), messageId=String(b.messageId || "");
    const row=await db.prepare("SELECT message_id AS messageId,chat_id AS chatId,author_id AS authorId FROM messages WHERE message_id=?").bind(messageId).first();
    if(!row || !(await isMember(db,row.chatId,user.sub))) fail("Message not found.",404);
    await assertRoomActive(row.chatId);
    if(Object.prototype.hasOwnProperty.call(b,"starred")) {
      await requireFeature("chat_star");
      await db.prepare("INSERT INTO message_user_states(message_id,user_id,starred) VALUES(?,?,?) ON CONFLICT(message_id,user_id) DO UPDATE SET starred=excluded.starred").bind(messageId,user.sub,b.starred?1:0).run();
    }
    if(b.read===true && row.authorId!==user.sub) {
      await requireFeature("chat_read_receipts");
      await db.prepare("INSERT INTO message_user_states(message_id,user_id,read_at) VALUES(?,?,CURRENT_TIMESTAMP) ON CONFLICT(message_id,user_id) DO UPDATE SET read_at=COALESCE(read_at,CURRENT_TIMESTAMP)").bind(messageId,user.sub).run();
      await emit(db,[row.authorId],{type:"message_read",chatId:row.chatId,messageId,readerId:user.sub});
    }
    const state=await db.prepare("SELECT starred,read_at AS readAt FROM message_user_states WHERE message_id=? AND user_id=?").bind(messageId,user.sub).first();
    return json({messageId,starred:!!state?.starred,readAt:state?.readAt || null});
  }
  if(path==="/v1/chats" && method==="POST") {
    // The administrator is a separate app_settings identity, not a row in users.
    // Reject this unsupported operation explicitly instead of leaking a D1 FK error.
    if(user.role==="ADMIN" || user.sub==="admin") fail("Administrator accounts cannot create user chats.",403);
    await requireFeature("chat_messages");
    const b=await bodyJson(req), ids=[...new Set((Array.isArray(b.memberIds)?b.memberIds:[]).map(String))];
    if(!ids.length || ids.length>20 || ids.some(x=>!validId(x) || x===user.sub)) fail("Select 1 to 20 valid contact IDs.",400);
    const chatType=ids.length>1 ? "GROUP" : "DIRECT";
    const displayName=String(b.name || "").trim().slice(0,48);
    const icon=String(b.icon || "👥").slice(0,12);
    if(chatType==="GROUP") {
      await requireFeature("chat_groups");
      if(!displayName) fail("Group name is required.",400);
    }
    const marks=ids.map(()=>"?").join(",");
    const found=await db.prepare("SELECT user_id FROM users WHERE user_id IN ("+marks+")").bind(...ids).all();
    if((found.results || []).length!==ids.length) fail("One or more contacts were not found.",404);
    if(chatType==="DIRECT") {
      const otherId=ids[0];
      const pairKey=[user.sub,otherId].sort().join(":");
      const mapped=await db.prepare("SELECT chat_id AS chatId FROM direct_chat_pairs WHERE pair_key=?").bind(pairKey).first();
      if(mapped) return json({chatId:mapped.chatId,memberIds:[user.sub,otherId],chatType:"DIRECT",name:"",icon,reused:true},200);

      // Adopt the best populated legacy thread before creating anything new.
      const legacy=await db.prepare("SELECT c.chat_id AS chatId FROM chats c WHERE EXISTS(SELECT 1 FROM chat_members mine WHERE mine.chat_id=c.chat_id AND mine.user_id=?) AND EXISTS(SELECT 1 FROM chat_members other WHERE other.chat_id=c.chat_id AND other.user_id=?) AND (SELECT COUNT(*) FROM chat_members members WHERE members.chat_id=c.chat_id)=2 ORDER BY (SELECT COUNT(*) FROM messages m WHERE m.chat_id=c.chat_id AND m.deleted_at IS NULL) DESC,c.created_at ASC,c.chat_id ASC LIMIT 1").bind(user.sub,otherId).first();
      if(legacy) {
        await db.prepare("INSERT OR IGNORE INTO direct_chat_pairs(pair_key,chat_id) VALUES(?,?)").bind(pairKey,legacy.chatId).run();
        const canonical=await db.prepare("SELECT chat_id AS chatId FROM direct_chat_pairs WHERE pair_key=?").bind(pairKey).first();
        return json({chatId:canonical.chatId,memberIds:[user.sub,otherId],chatType:"DIRECT",name:"",icon,reused:true},200);
      }

      // The mapping's primary key serializes concurrent create requests. Only its winner
      // gets members/metadata; losing candidates are removed in the same D1 transaction.
      const candidateId=randomId();
      await db.batch([
        db.prepare("INSERT INTO chats(chat_id,created_by) VALUES(?,?)").bind(candidateId,user.sub),
        db.prepare("INSERT OR IGNORE INTO direct_chat_pairs(pair_key,chat_id) VALUES(?,?)").bind(pairKey,candidateId),
        db.prepare("INSERT INTO chat_members(chat_id,user_id) SELECT ?,? WHERE EXISTS(SELECT 1 FROM direct_chat_pairs WHERE pair_key=? AND chat_id=?)").bind(candidateId,user.sub,pairKey,candidateId),
        db.prepare("INSERT INTO chat_members(chat_id,user_id) SELECT ?,? WHERE EXISTS(SELECT 1 FROM direct_chat_pairs WHERE pair_key=? AND chat_id=?)").bind(candidateId,otherId,pairKey,candidateId),
        db.prepare("INSERT INTO chat_metadata(chat_id,chat_type,display_name,icon) SELECT ?,'DIRECT','',? WHERE EXISTS(SELECT 1 FROM direct_chat_pairs WHERE pair_key=? AND chat_id=?)").bind(candidateId,icon,pairKey,candidateId),
        db.prepare("DELETE FROM chats WHERE chat_id=? AND NOT EXISTS(SELECT 1 FROM direct_chat_pairs WHERE pair_key=? AND chat_id=?)").bind(candidateId,pairKey,candidateId)
      ]);
      const canonical=await db.prepare("SELECT chat_id AS chatId FROM direct_chat_pairs WHERE pair_key=?").bind(pairKey).first();
      if(!canonical) fail("Direct chat could not be reserved. Please retry.",503);
      const created=canonical.chatId===candidateId;
      if(created) await emit(db,[user.sub,otherId],{type:"chat_created",chatId:candidateId,createdBy:user.sub,chatType:"DIRECT",name:"",icon});
      return json({chatId:canonical.chatId,memberIds:[user.sub,otherId],chatType:"DIRECT",name:"",icon,reused:!created},created?201:200);
    }
    const chatId=randomId();
    const createStatements=[
      db.prepare("INSERT INTO chats(chat_id,created_by) VALUES(?,?)").bind(chatId,user.sub),
      ...[user.sub,...ids].map(id=>db.prepare("INSERT INTO chat_members(chat_id,user_id) VALUES(?,?)").bind(chatId,id)),
      db.prepare("INSERT INTO chat_metadata(chat_id,chat_type,display_name,icon) VALUES(?,?,?,?)").bind(chatId,chatType,displayName,icon)
    ];
    if(chatType==="GROUP") createStatements.push(
      db.prepare("INSERT INTO group_admins(chat_id,user_id,appointed_by) VALUES(?,?,?)").bind(chatId,user.sub,user.sub)
    );
    await db.batch(createStatements);
    await emit(db,[user.sub,...ids],{type:"chat_created",chatId,createdBy:user.sub,chatType,name:displayName,icon});
    return json({chatId,memberIds:[user.sub,...ids],chatType,name:displayName,icon},201);
  }
  if(path==="/v1/chats" && method==="GET") {
    const rows=await db.prepare("SELECT c.chat_id AS chatId,c.created_at AS createdAt,COALESCE(meta.chat_type,CASE WHEN (SELECT COUNT(*) FROM chat_members cm2 WHERE cm2.chat_id=c.chat_id)>2 THEN 'GROUP' ELSE 'DIRECT' END) AS chatType,COALESCE(meta.display_name,'') AS name,COALESCE(meta.icon,'👥') AS icon,COALESCE(settings.pinned,0) AS pinned,settings.muted_until AS mutedUntil,COALESCE(settings.locked,0) AS locked,COALESCE(c.disappearing_seconds,0) AS disappearingSeconds,(SELECT json_group_array(user_id) FROM chat_members cm WHERE cm.chat_id=c.chat_id) AS membersJson,CASE WHEN EXISTS(SELECT 1 FROM group_admins ga WHERE ga.chat_id=c.chat_id AND ga.user_id=?) THEN 'Group Admin' ELSE 'Member' END AS myRole FROM chats c LEFT JOIN chat_metadata meta ON meta.chat_id=c.chat_id LEFT JOIN chat_user_settings settings ON settings.chat_id=c.chat_id AND settings.user_id=? WHERE EXISTS(SELECT 1 FROM chat_members mine WHERE mine.chat_id=c.chat_id AND mine.user_id=?) AND NOT EXISTS(SELECT 1 FROM vip_rooms vr WHERE vr.chat_id=c.chat_id AND datetime(vr.expires_at)<=CURRENT_TIMESTAMP) AND (COALESCE(meta.chat_type,CASE WHEN (SELECT COUNT(*) FROM chat_members cm2 WHERE cm2.chat_id=c.chat_id)>2 THEN 'GROUP' ELSE 'DIRECT' END)<>'DIRECT' OR NOT EXISTS(SELECT 1 FROM direct_chat_pairs dcp WHERE dcp.pair_key=(SELECT MIN(pair_member.user_id)||':'||MAX(pair_member.user_id) FROM chat_members pair_member WHERE pair_member.chat_id=c.chat_id) AND dcp.chat_id<>c.chat_id)) ORDER BY COALESCE(settings.pinned,0) DESC,c.created_at DESC").bind(user.sub,user.sub,user.sub).all();
    return json({chats:(rows.results || []).map(x=>({chatId:x.chatId,createdAt:x.createdAt,chatType:x.chatType,name:x.name,icon:x.icon,pinned:!!x.pinned,mutedUntil:x.mutedUntil,locked:!!x.locked,disappearingSeconds:Number(x.disappearingSeconds || 0),memberIds:JSON.parse(x.membersJson || "[]"),myRole:x.myRole||"Member"}))});
  }
  m=path.match(/^\/v1\/chats\/([^/]+)\/messages$/);
  if(m && method==="GET") {
    const chatId=decodeURIComponent(m[1]); if(!(await isMember(db,chatId,user.sub))) fail("Chat membership required.",403);
    const vipRoomExpiry=await db.prepare("SELECT starts_at AS startsAt,expires_at AS expiresAt FROM vip_rooms WHERE chat_id=?").bind(chatId).first();
    if(vipRoomExpiry && Date.parse(vipRoomExpiry.startsAt)>Date.now()) fail("Red Room has not started yet.",425);
    if(vipRoomExpiry && Date.parse(vipRoomExpiry.expiresAt)<=Date.now()) fail("Red Room has expired.",410);
    const incoming=await db.prepare("SELECT message_id AS messageId,author_id AS authorId FROM messages WHERE chat_id=? AND author_id<>? AND deleted_at IS NULL").bind(chatId,user.sub).all();
    const incomingRows=incoming.results || [];
    const deliveryResults=incomingRows.length ? await db.batch(incomingRows.map(item =>
      db.prepare("INSERT INTO message_user_states(message_id,user_id,delivered_at) VALUES(?,?,CURRENT_TIMESTAMP) ON CONFLICT(message_id,user_id) DO UPDATE SET delivered_at=COALESCE(delivered_at,CURRENT_TIMESTAMP) WHERE message_user_states.delivered_at IS NULL").bind(item.messageId,user.sub)
    )) : [];
    const newlyDelivered=incomingRows.filter((item,index)=>Number(deliveryResults[index]?.meta?.changes || 0)>0);
    for(const authorId of [...new Set(newlyDelivered.map(x=>x.authorId))]) {
      await emit(db,[authorId],{type:"messages_delivered",chatId,recipientId:user.sub,messageIds:newlyDelivered.filter(x=>x.authorId===authorId).map(x=>x.messageId)});
    }
    const rows=await db.prepare("SELECT m.message_id AS messageId,m.chat_id AS chatId,m.author_id AS authorId,m.envelope_json AS envelopeJson,m.drive_file_id AS driveFileId,m.message_type AS messageType,m.created_at AS createdAt,m.edited_at AS editedAt,m.deleted_at AS deletedAt,m.expires_at AS expiresAt,(SELECT COUNT(*) FROM message_user_states ds WHERE ds.message_id=m.message_id AND ds.delivered_at IS NOT NULL AND ds.user_id<>m.author_id) AS deliveredCount,(SELECT COUNT(*) FROM message_user_states rs WHERE rs.message_id=m.message_id AND rs.read_at IS NOT NULL AND rs.user_id<>m.author_id) AS readCount,(SELECT COUNT(*) FROM chat_members rc WHERE rc.chat_id=m.chat_id AND rc.user_id<>m.author_id) AS recipientCount,(SELECT starred FROM message_user_states ss WHERE ss.message_id=m.message_id AND ss.user_id=?) AS starred,(SELECT read_at FROM message_user_states mine WHERE mine.message_id=m.message_id AND mine.user_id=?) AS myReadAt FROM messages m WHERE m.chat_id=? AND (m.expires_at IS NULL OR datetime(m.expires_at)>CURRENT_TIMESTAMP) ORDER BY m.created_at DESC,m.rowid DESC LIMIT 200").bind(user.sub,user.sub,chatId).all();
    const adminReplies=await db.prepare("SELECT reply_id AS messageId,chat_id AS chatId,'admin' AS authorId,envelope_json AS envelopeJson,NULL AS driveFileId,message_type AS messageType,created_at AS createdAt,NULL AS editedAt,deleted_at AS deletedAt,expires_at AS expiresAt,0 AS deliveredCount,0 AS readCount,0 AS recipientCount,0 AS starred,NULL AS myReadAt FROM admin_chat_replies WHERE chat_id=? AND deleted_at IS NULL AND (expires_at IS NULL OR datetime(expires_at)>CURRENT_TIMESTAMP) ORDER BY created_at DESC LIMIT 200").bind(chatId).all();
    const combinedRows=[...(rows.results || []),...(adminReplies.results || [])]
      .sort((a,b)=>String(a.createdAt).localeCompare(String(b.createdAt)) || String(a.messageId).localeCompare(String(b.messageId)))
      .slice(-200);
    const messages=[];
    for(const row of combinedRows) {
      let envelope=null;
      if(!row.deletedAt) {
        if(row.envelopeJson) envelope=JSON.parse(row.envelopeJson);
        else if(row.driveFileId) envelope=JSON.parse(fromUtf8(await driveRead(db,env,row.driveFileId)));
      }
      messages.push({messageId:row.messageId,chatId:row.chatId,authorId:row.authorId,driveFileId:row.driveFileId,envelope,envelopeVersion:Number(envelope?.version || 1),messageType:row.messageType,createdAt:row.createdAt,editedAt:row.editedAt,deletedAt:row.deletedAt,expiresAt:row.expiresAt,readCount:Number(row.readCount || 0),deliveredCount:Number(row.deliveredCount || 0),recipientCount:Number(row.recipientCount || 0),starred:!!row.starred,myReadAt:row.myReadAt || null});
    }
    return json({messages});
  }
  if(m && method==="POST") {
    if(user.role==="ADMIN" || user.sub==="admin") fail("Administrator accounts are read-only and cannot send messages as users.",403);
    await requireFeature("chat_messages");
    const chatId=decodeURIComponent(m[1]); if(!(await isMember(db,chatId,user.sub))) fail("Chat membership required.",403);
    const vipRoomExpiry=await db.prepare("SELECT starts_at AS startsAt,expires_at AS expiresAt FROM vip_rooms WHERE chat_id=?").bind(chatId).first();
    if(vipRoomExpiry && Date.parse(vipRoomExpiry.startsAt)>Date.now()) fail("Red Room has not started yet.",425);
    if(vipRoomExpiry && Date.parse(vipRoomExpiry.expiresAt)<=Date.now()) fail("Red Room has expired.",410);
    const chatSize=await db.prepare("SELECT COUNT(*) AS memberCount FROM chat_members WHERE chat_id=?").bind(chatId).first();
    if(Number(chatSize?.memberCount || 0)<=2) {
      const blocked=await db.prepare("SELECT 1 AS yes FROM blocked_users WHERE (blocker_id=? AND blocked_user_id IN (SELECT user_id FROM chat_members WHERE chat_id=? AND user_id<>?)) OR (blocked_user_id=? AND blocker_id IN (SELECT user_id FROM chat_members WHERE chat_id=? AND user_id<>?)) LIMIT 1").bind(user.sub,chatId,user.sub,user.sub,chatId,user.sub).first();
      if(blocked) fail("Message cannot be sent because a participant is blocked.",403);
    }
    const restriction=await db.prepare("SELECT restriction_type AS type,reason,expires_at AS expiresAt FROM user_restrictions WHERE user_id=? AND active=1 AND restriction_type IN ('AUTO_BLOCK','BAN') AND (expires_at IS NULL OR datetime(expires_at)>CURRENT_TIMESTAMP) ORDER BY created_at DESC LIMIT 1").bind(user.sub).first();
    if(restriction) fail("Account messaging is temporarily restricted: "+String(restriction.reason || restriction.type).slice(0,160),403);
    const userMessagesEnabled=await setting(db,"user_messages_enabled:"+user.sub);
    if(userMessagesEnabled==="false") fail("Messaging has been disabled for this account by Admin. Contact support if you think this is a mistake.",403);
    const b=await bodyJson(req), envelope=b.envelope;
    if(!envelope || typeof envelope!=="object" || typeof envelope.ciphertext!=="string" || typeof envelope.iv!=="string" || !envelope.wrappedKeys || typeof envelope.wrappedKeys!=="object") fail("Encrypted payload envelope is incomplete.",400);
    const envelopeVersion=Number(envelope.version || b.envelopeVersion || 1);
    if(![1,2].includes(envelopeVersion)) fail("Unsupported encrypted envelope version.",400);
    envelope.version=envelopeVersion;
    if(JSON.stringify(envelope).length>20*1024*1024) fail("Encrypted message is too large.",413);
    const clientMessageId=String(b.clientMessageId || "");
    if(clientMessageId && !/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(clientMessageId)) fail("clientMessageId must be a UUID v4.",400);
    const id=clientMessageId || randomId(), type=String(b.messageType || "text").slice(0,32).toLowerCase();
    const existing=await db.prepare("SELECT message_id AS messageId,chat_id AS chatId,author_id AS authorId,created_at AS createdAt FROM messages WHERE message_id=?").bind(id).first();
    if(existing) {
      if(existing.chatId!==chatId || existing.authorId!==user.sub) fail("Message ID already belongs to another message.",409);
      return json({message:{messageId:id,chatId,authorId:user.sub,messageType:type,createdAt:existing.createdAt,duplicate:true}},200);
    }
    if(type==="video" || type.startsWith("video/")) await requireFeature("videos_send");
    if(type==="audio" || type==="voice" || type.startsWith("audio/")) await requireFeature("audio_voice_send");
    if(type==="file" || type==="attachment") await requireFeature("files_attachments");
    const expiry=await db.prepare("SELECT disappearing_seconds FROM chats WHERE chat_id=?").bind(chatId).first();
    const seconds=Number(expiry?.disappearing_seconds || 0);
    const expiresAt=seconds>0 ? new Date(Date.now()+seconds*1000).toISOString() : null;
    const inserted=await db.prepare("INSERT OR IGNORE INTO messages(message_id,chat_id,author_id,envelope_json,message_type,expires_at) VALUES(?,?,?,?,?,?)").bind(id,chatId,user.sub,JSON.stringify(envelope),type,expiresAt).run();
    if(Number(inserted.meta?.changes||0)!==1) {
      const concurrent=await db.prepare("SELECT message_id AS messageId,chat_id AS chatId,author_id AS authorId,created_at AS createdAt FROM messages WHERE message_id=?").bind(id).first();
      if(concurrent && concurrent.chatId===chatId && concurrent.authorId===user.sub) {
        return json({message:{messageId:id,chatId,authorId:user.sub,messageType:type,createdAt:concurrent.createdAt,duplicate:true}},200);
      }
      fail("Message could not be saved because its identifier is already in use.",409);
    }
    const message={messageId:id,chatId,authorId:user.sub,driveFileId:null,envelope,messageType:type,createdAt:new Date().toISOString()};
    await emit(db,await chatMembers(db,chatId),{type:"message_created",chatId,message});
    return json({message},201);
  }
  m=path.match(/^\/v1\/messages\/([^/]+)$/);
  if(m && method==="PATCH") {
    await requireFeature("chat_messages");
    const id=decodeURIComponent(m[1]), row=await db.prepare("SELECT message_id,chat_id,author_id FROM messages WHERE message_id=? AND deleted_at IS NULL").bind(id).first();
    if(!row) fail("Message not found.",404); await assertRoomActive(row.chat_id); if(row.author_id!==user.sub) fail("Only the message author can edit it.",403);
    const b=await bodyJson(req), envelope=b.envelope;
    if(!envelope || typeof envelope.ciphertext!=="string" || typeof envelope.iv!=="string" || !envelope.wrappedKeys) fail("Encrypted payload envelope is incomplete.",400);
    const envelopeVersion=Number(envelope.version || b.envelopeVersion || 1);
    if(![1,2].includes(envelopeVersion)) fail("Unsupported encrypted envelope version.",400);
    envelope.version=envelopeVersion;
    await db.prepare("UPDATE messages SET envelope_json=?,edited_at=CURRENT_TIMESTAMP WHERE message_id=?").bind(JSON.stringify(envelope),id).run();
    await emit(db,await chatMembers(db,row.chat_id),{type:"message_edited",chatId:row.chat_id,messageId:id,authorId:user.sub});
    return json({updated:true});
  }
  if(m && method==="DELETE") {
    await requireFeature("chat_messages");
    const id=decodeURIComponent(m[1]), row=await db.prepare("SELECT message_id,chat_id,author_id,envelope_json,drive_file_id,message_type,created_at,edited_at FROM messages WHERE message_id=? AND deleted_at IS NULL").bind(id).first();
    if(!row) fail("Message not found.",404); await assertRoomActive(row.chat_id); if(row.author_id!==user.sub) fail("Only the message author can delete it.",403);
    await db.prepare("INSERT INTO safety_archive(archive_id,entity_type,entity_id,user_id,drive_file_id,payload_json,created_at,expires_at) VALUES(?,?,?,?,?,?,CURRENT_TIMESTAMP,datetime('now','+3 years'))").bind(randomId(),"message",id,user.sub,row.drive_file_id,JSON.stringify(row)).run();
    await db.prepare("UPDATE messages SET deleted_at=CURRENT_TIMESTAMP WHERE message_id=?").bind(id).run();
    await emit(db,await chatMembers(db,row.chat_id),{type:"message_deleted",chatId:row.chat_id,messageId:id});
    return json({deleted:true});
  }
  m=path.match(/^\/v1\/messages\/([^/]+)\/reactions$/);
  if(m && method==="POST") {
    await requireFeature("chat_messages");
    const id=decodeURIComponent(m[1]), b=await bodyJson(req), reaction=String(b.reaction || "");
    if(!["thumbs_up","thumbs_down","comment"].includes(reaction)) fail("Unsupported reaction.",400);
    const row=await db.prepare("SELECT chat_id FROM messages WHERE message_id=? AND deleted_at IS NULL").bind(id).first();
    if(!row || !(await isMember(db,row.chat_id,user.sub))) fail("Message not found.",404);
    await assertRoomActive(row.chat_id);
    let comment=null;
    if(reaction==="comment") {
      const e=b.commentEnvelope;
      if(!e || typeof e.ciphertext!=="string" || typeof e.iv!=="string" || !e.wrappedKeys) fail("Comment must be submitted as a client-encrypted envelope.",400);
      comment=JSON.stringify(e); if(comment.length>100000) fail("Encrypted comment is too large.",413);
    }
    await db.prepare("INSERT INTO message_reactions(message_id,user_id,reaction,comment_envelope_json) VALUES(?,?,?,?) ON CONFLICT(message_id,user_id) DO UPDATE SET reaction=excluded.reaction,comment_envelope_json=excluded.comment_envelope_json,created_at=CURRENT_TIMESTAMP").bind(id,user.sub,reaction,comment).run();
    await emit(db,await chatMembers(db,row.chat_id),{type:"reaction_updated",messageId:id,userId:user.sub,reaction});
    return json({saved:true});
  }
  if(path==="/v1/statuses" && method==="POST") {
    await requireFeature("statuses");
    const b=await bodyJson(req), visibility=String(b.visibility || ""), selected=[...new Set((Array.isArray(b.selectedUserIds)?b.selectedUserIds:[]).map(String))];
    const expires=new Date(b.expiresAt || Date.now()+86400000);
    if(!["ALL","PRIVATE","SELECTED"].includes(visibility) || !Number.isFinite(expires.getTime()) || expires<=new Date() || expires>Date.now()+7*86400000) fail("Invalid status visibility or expiry.",400);
    if((visibility==="SELECTED" || visibility==="ALL") && (selected.length>100 || selected.some(x=>!validId(x)))) fail("Choose valid contact IDs.",400);
    if(visibility==="SELECTED" && !selected.length) fail("Choose at least one selected viewer.",400);
    if(visibility==="PRIVATE" && selected.length) fail("Private status cannot include contacts.",400);
    if(visibility==="SELECTED" || (visibility==="ALL" && selected.length)) {
      const marks=selected.map(()=>"?").join(",");
      const found=await db.prepare("SELECT u.user_id FROM users u WHERE u.user_id IN ("+marks+") AND EXISTS(SELECT 1 FROM user_contacts c WHERE c.owner_id=? AND c.contact_id=u.user_id)").bind(...selected,user.sub).all();
      if((found.results || []).length!==selected.length) fail("Every status viewer must be a saved contact.",403);
    }
    const envelope=b.envelope, id=randomId();
    if(!envelope || typeof envelope!=="object" || typeof envelope.ciphertext!=="string" || typeof envelope.iv!=="string" || !envelope.wrappedKeys || typeof envelope.wrappedKeys!=="object") fail("Encrypted status envelope is incomplete.",400);
    // Keep normal text/small media statuses in D1. Google Drive is required only for large encrypted media.
    const serializedEnvelope=JSON.stringify(envelope);
    const driveFileId=serializedEnvelope.length>900000 ? await envelopeToDrive(db,env,envelope,"status") : null;
    const inlineEnvelope=driveFileId
      ? JSON.stringify({storedInDrive:true,contentType:String(envelope.contentType || "application/octet-stream"),originalName:String(envelope.originalName || "")})
      : serializedEnvelope;
    await db.prepare("INSERT INTO statuses(status_id,owner_id,envelope_json,drive_file_id,visibility,selected_user_ids_json,expires_at) VALUES(?,?,?,?,?,?,?)").bind(id,user.sub,inlineEnvelope,driveFileId,visibility,JSON.stringify(selected),expires.toISOString()).run();
    const recipients=visibility==="PRIVATE" ? [user.sub] : [...selected,user.sub];
    await emit(db,recipients,{type:"status_created",statusId:id});
    return json({statusId:id,createdAt:new Date().toISOString(),visibility},201);
  }
  if(path==="/v1/statuses" && method==="GET") {
    const rows=await db.prepare("SELECT status_id AS statusId,owner_id AS ownerId,envelope_json AS envelopeJson,drive_file_id AS driveFileId,visibility,selected_user_ids_json AS selectedJson,created_at AS createdAt,expires_at AS expiresAt,EXISTS(SELECT 1 FROM status_views sv WHERE sv.status_id=statuses.status_id AND sv.viewer_id=?) AS viewedByMe,(SELECT COUNT(*) FROM status_views sv2 WHERE sv2.status_id=statuses.status_id) AS viewCount FROM statuses WHERE expires_at>? AND (owner_id=? OR (visibility='ALL' AND EXISTS(SELECT 1 FROM user_contacts c WHERE c.owner_id=statuses.owner_id AND c.contact_id=?)) OR (visibility='SELECTED' AND EXISTS(SELECT 1 FROM json_each(statuses.selected_user_ids_json) WHERE value=?))) ORDER BY created_at DESC LIMIT 100").bind(user.sub,new Date().toISOString(),user.sub,user.sub,user.sub).all();
    const statuses=[];
    for(const row of (rows.results || [])) {
      let envelope=row.envelopeJson ? JSON.parse(row.envelopeJson) : null;
      if((!envelope || typeof envelope.ciphertext!=="string") && row.driveFileId) {
        try { envelope=JSON.parse(fromUtf8(await driveRead(db,env,row.driveFileId))); }
        catch { envelope=null; }
      }
      statuses.push({statusId:row.statusId,ownerId:row.ownerId,envelope,driveFileId:row.driveFileId,visibility:row.visibility,createdAt:row.createdAt,expiresAt:row.expiresAt,viewedByMe:!!row.viewedByMe,viewCount:Number(row.viewCount||0)});
    }
    return json({statuses});
  }
  m=path.match(/^\/v1\/statuses\/([^/]+)\/view$/);
  if(m && method==="POST") {
    const id=decodeURIComponent(m[1]);
    const row=await db.prepare("SELECT status_id AS statusId,owner_id AS ownerId,visibility,selected_user_ids_json AS selectedJson,expires_at AS expiresAt FROM statuses WHERE status_id=?").bind(id).first();
    if(!row || new Date(row.expiresAt)<=new Date()) fail("Status not found or expired.",404);
    if(row.ownerId!==user.sub) {
      let allowed=false;
      if(row.visibility==="ALL") allowed=!!(await db.prepare("SELECT 1 AS yes FROM user_contacts WHERE owner_id=? AND contact_id=?").bind(row.ownerId,user.sub).first());
      if(row.visibility==="SELECTED") allowed=!!(await db.prepare("SELECT 1 AS yes FROM json_each(?) WHERE value=?").bind(row.selectedJson || "[]",user.sub).first());
      if(!allowed) fail("You are not allowed to view this status.",403);
      await db.prepare("INSERT OR IGNORE INTO status_views(status_id,viewer_id) VALUES(?,?)").bind(id,user.sub).run();
    }
    return json({viewed:true});
  }
  m=path.match(/^\/v1\/statuses\/([^/]+)$/);
  if(m && method==="DELETE") {
    const id=decodeURIComponent(m[1]), row=await db.prepare("SELECT drive_file_id FROM statuses WHERE status_id=? AND owner_id=?").bind(id,user.sub).first();
    if(!row) fail("Status not found.",404);
    await db.prepare("DELETE FROM statuses WHERE status_id=? AND owner_id=?").bind(id,user.sub).run();
    await driveDelete(db,env,row.drive_file_id); return json({deleted:true});
  }
  if(path==="/v1/drive/upload" && method==="POST") {
    const chatId=req.headers.get("X-Chat-Id") || "";
    if(!chatId || !(await isMember(db,chatId,user.sub))) fail("A valid chat membership is required to upload an attachment.",403);
    await requireFeature("chat_messages");
    await requireFeature("files_attachments");
    const mimeHint=String(req.headers.get("X-File-Mime-Type") || "").toLowerCase();
    if(mimeHint.startsWith("video/")) await requireFeature("videos_send");
    if(mimeHint.startsWith("audio/")) await requireFeature("audio_voice_send");
    const bytes=new Uint8Array(await req.arrayBuffer());
    if(!bytes.length) fail("Encrypted file bytes required.",400);
    if(bytes.length>MAX_ATTACHMENT) fail("Maximum encrypted attachment envelope size is 35 MB.",413);
    const name=cleanName(req.headers.get("X-File-Name")), mime=String(req.headers.get("X-File-Mime-Type") || "application/octet-stream").slice(0,120);
    const parsedOriginalSize=Number(req.headers.get("X-File-Original-Size") || bytes.length);
    const originalSize=Number.isSafeInteger(parsedOriginalSize) && parsedOriginalSize>=0 && parsedOriginalSize<=25*1024*1024 ? parsedOriginalSize : bytes.length;
    const file=await driveWrite(db,env,user.sub+"-"+Date.now()+"-"+name+".enc",bytes,"application/octet-stream");
    await db.prepare("INSERT INTO attachments(file_id,chat_id,owner_id,file_name) VALUES(?,?,?,?)").bind(file.id,chatId,user.sub,name).run();
    await putSetting(db,"attachment_meta:"+file.id,JSON.stringify({mimeType:mime,size:originalSize,encryptedSize:bytes.length,driveMimeType:file.mimeType || "application/octet-stream"}));
    await emit(db,await chatMembers(db,chatId),{type:"attachment_uploaded",chatId,fileId:file.id,ownerId:user.sub});
    return json({fileId:file.id,name,size:originalSize,encryptedSize:bytes.length,mimeType:mime},201);
  }
  m=path.match(/^\/v1\/drive\/files\/([^/]+)$/);
  if(m && method==="GET") {
    const id=decodeURIComponent(m[1]), row=await db.prepare("SELECT chat_id,file_name FROM attachments WHERE file_id=?").bind(id).first();
    if(!row || (user.sub!=="admin" && !(await isMember(db,row.chat_id,user.sub)))) fail("Attachment not found.",404);
    if(user.sub==="admin") {
      await db.prepare("INSERT INTO admin_message_access_log(access_id,admin_id,message_id,resource_id,action) VALUES(?,?,NULL,?,'attachment_download')").bind(randomId(),user.sub,id).run();
      await audit(db,user.sub,"admin_attachment_downloaded",id,"Downloaded encrypted attachment for local decryption","admin-content-access");
    }
    const bytes=await driveRead(db,env,id);
    return new Response(bytes,{status:200,headers:{...CORS,"Content-Type":"application/octet-stream","Content-Disposition":"attachment; filename=\""+cleanName(row.file_name)+".enc\"","Cache-Control":"no-store"}});
  }
  if(path==="/v1/realtime/poll" && method==="GET") {
    const after=Math.max(0,Number(url.searchParams.get("after") || 0));
    // A first-time client has no saved cursor. Return only the newest page so it can
    // bootstrap without replaying the account's entire historical notification inbox.
    const rows=after===0
      ? await db.prepare("SELECT event_id AS eventId,event_json AS eventJson,created_at AS createdAt FROM realtime_events WHERE user_id=? ORDER BY event_id DESC LIMIT 100").bind(user.sub).all()
      : await db.prepare("SELECT event_id AS eventId,event_json AS eventJson,created_at AS createdAt FROM realtime_events WHERE user_id=? AND event_id>? ORDER BY event_id ASC LIMIT 100").bind(user.sub,after).all();
    const ordered=(rows.results || []);
    if(after===0) ordered.reverse();
    const events=ordered.map(x=>({eventId:x.eventId,createdAt:x.createdAt,...JSON.parse(x.eventJson)}));
    return json({events,cursor:events.length ? events[events.length-1].eventId : after});
  }
  if(path==="/v1/admin/monitoring" && method==="GET") {
    if(user.role!=="ADMIN") fail("Administrator access required.",403);
    const [audits,feedback,users,activity]=await Promise.all([
      db.prepare("SELECT user_id AS userId,event_type AS type,tool_id AS toolId,query_summary AS query,category,created_at AS timestamp FROM audit_events ORDER BY created_at DESC LIMIT 250").all(),
      db.prepare("SELECT feedback_id AS id,user_id AS userId,category,message,created_at AS timestamp FROM feedback ORDER BY created_at DESC LIMIT 250").all(),
      db.prepare("SELECT COUNT(*) AS total FROM users").first(),
      db.prepare("SELECT category,COUNT(*) AS total FROM audit_events WHERE created_at>=datetime('now','-7 days') GROUP BY category ORDER BY total DESC").all()
    ]);
    return json({audits:audits.results || [],feedback:feedback.results || [],totalUsers:users.total || 0,segments:activity.results || []});
  }
  if(path==="/v1/admin/audit" && method==="POST") {
    const b=await bodyJson(req);
    // Audit records contain usage metadata only; never persist a user's raw prompt.
    const promptLength=String(b.query || "").length;
    await audit(db,user.sub,b.type,b.toolId,"[prompt content omitted; chars="+promptLength+"]",b.category);
    return json({accepted:true,contentStored:false},202);
  }
  if(path==="/v1/app-issue" && method==="POST") {
    await requireFeature("app_issue");
    const b=await bodyJson(req), message=String(b.message || "").trim().slice(0,4000);
    if(!message) fail("App issue description is required.",400);
    await db.prepare("INSERT INTO feedback(feedback_id,user_id,category,message) VALUES(?,?,?,?)").bind(randomId(),user.sub,"app_issue",message).run();
    await audit(db,user.sub,"app_issue_submitted",null,"App issue submitted","app-issue");
    return json({accepted:true,category:"app_issue"},202);
  }
  if(path==="/v1/feedback" && method==="POST") {
    const b=await bodyJson(req), category=String(b.category || "comment").slice(0,80), message=String(b.message || "").slice(0,4000);
    if(category==="app_issue") await requireFeature("app_issue");
    if(!message && !["thumbs_up","thumbs_down","reflect_status"].includes(category)) fail("Feedback message is empty.",400);
    await db.prepare("INSERT INTO feedback(feedback_id,user_id,category,message) VALUES(?,?,?,?)").bind(randomId(),user.sub,category,message).run();
    if(category==="app_issue") await audit(db,user.sub,"app_issue_submitted",null,"App issue submitted","app-issue");
    return json({accepted:true},202);
  }
  fail("Route not found.",404);
}

async function driveCallback(req,env,db) {
  const url=new URL(req.url), state=url.searchParams.get("state") || "", code=url.searchParams.get("code") || "";
  if(!state || !code) return new Response("Google Drive authorization could not be verified. Return to Shahzad premium and retry.",{status:400,headers:{"Content-Type":"text/plain; charset=utf-8"}});
  const row=await db.prepare("SELECT admin_user,expires_at FROM drive_oauth_states WHERE state=?").bind(state).first();
  if(!row || new Date(row.expires_at)<=new Date()) {
    await db.prepare("DELETE FROM drive_oauth_states WHERE state=?").bind(state).run();
    return new Response("Google Drive authorization state is invalid or expired.",{status:400});
  }
  await db.prepare("DELETE FROM drive_oauth_states WHERE state=?").bind(state).run();
  const c=googleConfig(env);
  const tokenResponse=await fetch("https://oauth2.googleapis.com/token",{method:"POST",headers:{"Content-Type":"application/x-www-form-urlencoded"},body:new URLSearchParams({code,client_id:c.clientId,client_secret:c.clientSecret,redirect_uri:c.redirect,grant_type:"authorization_code"})});
  const tokens=await tokenResponse.json().catch(()=>({}));
  if(!tokenResponse.ok || !tokens.access_token) {
    console.error("google_drive_token_exchange_failed", {status:tokenResponse.status,error:tokens.error || "unknown"});
    return new Response("Google authorization code exchange failed. Check the OAuth Client ID, Client Secret, redirect URI, and Google Drive API configuration, then reconnect.",{status:502,headers:{"Content-Type":"text/plain; charset=utf-8","Cache-Control":"no-store"}});
  }
  if(tokens.refresh_token) {
    await putSetting(db,"drive_refresh_token_enc",await encryptSecret(tokens.refresh_token,env));
  } else {
    const existing=await setting(db,"drive_refresh_token_enc");
    if(!existing) return new Response("Google granted temporary access but did not issue offline access. Remove this app's existing access from your Google Account, then reconnect and approve offline access.",{status:400,headers:{"Content-Type":"text/plain; charset=utf-8","Cache-Control":"no-store"}});
  }
  await putSetting(db,"drive_connected_at",new Date().toISOString());
  return new Response("<!doctype html><html><meta name='viewport' content='width=device-width'><body style='font-family:system-ui;padding:24px;background:#062532;color:#eaffff'><h2>Google Drive connected</h2><p>Return to Shahzad premium and refresh connection status.</p></body></html>",{headers:{"Content-Type":"text/html; charset=utf-8","Cache-Control":"no-store"}});
}

export default {
  async scheduled(event,env,ctx) {
    const db=env.dp || env.DB;
    const expiredRooms=await db.prepare("SELECT room_id AS roomId,chat_id AS chatId FROM vip_rooms WHERE expires_at<=CURRENT_TIMESTAMP LIMIT 100").all();
    for(const room of (expiredRooms.results || [])) {
      const files=await db.prepare("SELECT file_id AS fileId FROM attachments WHERE chat_id=?").bind(room.chatId).all();
      let storageReady=true;
      for(const file of (files.results || [])) {
        try { await driveDelete(db,env,file.fileId); }
        catch(e) { storageReady=false; console.error("secret_room_file_purge_failed",room.roomId,e.message); }
      }
      if(storageReady) await db.prepare("DELETE FROM chats WHERE chat_id=?").bind(room.chatId).run();
    }
    await db.prepare("DELETE FROM membership_leave_audit WHERE expires_at<=CURRENT_TIMESTAMP").run();
    await db.prepare("DELETE FROM api_rate_limits WHERE updated_at<=datetime('now','-1 day')").run();
    const expired=await db.prepare("SELECT archive_id,entity_type,entity_id,drive_file_id FROM safety_archive WHERE expires_at<=CURRENT_TIMESTAMP LIMIT 100").all();
    for(const item of (expired.results || [])) {
      if(item.drive_file_id) { try { await driveDelete(db,env,item.drive_file_id); } catch(e) { console.error("archive_drive_purge_failed",item.entity_id,e.message); continue; } }
      if(item.entity_type==="message") await db.prepare("DELETE FROM messages WHERE message_id=? AND deleted_at IS NOT NULL").bind(item.entity_id).run();
      await db.prepare("DELETE FROM safety_archive WHERE archive_id=?").bind(item.archive_id).run();
    }
  },
  async fetch(request,env,ctx) {
    try {
      const url=new URL(request.url);
      if(url.pathname==="/v1/drive/oauth/callback" && request.method==="GET") return await driveCallback(request,env,env.dp || env.DB);
      if(url.pathname==="/v1/realtime" && request.headers.get("Upgrade")==="websocket") {
        const user=await auth(request,env,false), pair=new WebSocketPair(), client=pair[0], server=pair[1];
        server.accept();
        if(!sockets.has(user.sub)) sockets.set(user.sub,new Set());
        sockets.get(user.sub).add(server);
        server.send(JSON.stringify({type:"connected",userId:user.sub}));
        server.addEventListener("close",()=>{sockets.get(user.sub)?.delete(server);if(!sockets.get(user.sub)?.size)sockets.delete(user.sub);});
        server.addEventListener("message",event=>{try{const msg=JSON.parse(event.data);if(msg.type==="ping")server.send(JSON.stringify({type:"pong",at:Date.now()}));}catch{}});
        return new Response(null,{status:101,webSocket:client,headers:CORS});
      }
      return await handle(request,env);
    } catch(e) {
      const status=Number(e.status) || 500;
      if(status>=500) console.error("worker_request_failed",e && e.message);
      const requestPath=new URL(request.url).pathname;
      const aiPath=requestPath==="/v1/ai/chat" || requestPath==="/v1/ai/tool" || requestPath==="/v1/ai/summarize" || requestPath==="/v1/ai/attachment";
      const quotaEnforced=aiPath && env.ADAPTIVE_QUOTA_ENABLED==="true";
      const localFallbackAllowed=aiPath && !quotaEnforced && e?.localFallbackAllowed!==false;
      return json({
        error:status>=500 ? "The service could not complete this request. Check Worker secrets, D1 binding and Google Drive configuration." : e.message,
        quotaEnforced,localFallbackAllowed
      },status);
    }
  }
};