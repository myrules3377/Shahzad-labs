import crypto from "node:crypto";
import dns from "node:dns/promises";
import net from "node:net";
import http from "node:http";
import { Readable } from "node:stream";
import express from "express";
import cors from "cors";
import helmet from "helmet";
import rateLimit from "express-rate-limit";
import bcrypt from "bcryptjs";
import jwt from "jsonwebtoken";
import pg from "pg";
import { WebSocketServer, WebSocket } from "ws";
import { google } from "googleapis";
import cheerio from "cheerio";
import robotsParser from "robots-parser";

const { Pool } = pg;
const PORT = Number(process.env.PORT || 3000);
const DATABASE_URL = process.env.DATABASE_URL;
const JWT_SECRET = process.env.JWT_SECRET;
const ADMIN_SETUP_TOKEN = process.env.ADMIN_SETUP_TOKEN;
const DRIVE_TOKEN_ENCRYPTION_KEY = process.env.DRIVE_TOKEN_ENCRYPTION_KEY;
const GOOGLE_CLIENT_ID = process.env.GOOGLE_CLIENT_ID;
const GOOGLE_CLIENT_SECRET = process.env.GOOGLE_CLIENT_SECRET;
const GOOGLE_REDIRECT_URI = process.env.GOOGLE_REDIRECT_URI || (process.env.RENDER_EXTERNAL_URL ? new URL("/v1/drive/oauth/callback", process.env.RENDER_EXTERNAL_URL).toString() : "");
const APP_ORIGIN = process.env.APP_ORIGIN || "";

if (!DATABASE_URL || !JWT_SECRET || JWT_SECRET.length < 32 || !ADMIN_SETUP_TOKEN || ADMIN_SETUP_TOKEN.length < 24) {
  throw new Error("Missing required hosting environment values: DATABASE_URL, JWT_SECRET (32+ chars), ADMIN_SETUP_TOKEN (24+ chars).");
}
if (!DRIVE_TOKEN_ENCRYPTION_KEY || !/^(?:[0-9a-fA-F]{64}|[A-Za-z0-9+/_=-]{43,})$/.test(DRIVE_TOKEN_ENCRYPTION_KEY)) {
  throw new Error("DRIVE_TOKEN_ENCRYPTION_KEY must be a 32-byte hex or base64 key.");
}

const pool = new Pool({
  connectionString: DATABASE_URL,
  ssl: process.env.NODE_ENV === "production" ? { rejectUnauthorized: false } : undefined,
  max: 10,
  idleTimeoutMillis: 30_000,
  connectionTimeoutMillis: 10_000
});

const app = express();
app.disable("x-powered-by");
app.use(helmet({ crossOriginResourcePolicy: { policy: "cross-origin" } }));
app.use(cors({
  origin: APP_ORIGIN ? APP_ORIGIN.split(",").map(x => x.trim()).filter(Boolean) : false,
  methods: ["GET", "POST", "PATCH", "DELETE", "OPTIONS"],
  allowedHeaders: ["Authorization", "Content-Type", "X-File-Name", "X-Chat-Id"]
}));
app.use(express.json({ limit: "1mb" }));
app.use("/v1/drive/upload", express.raw({ type: "*/*", limit: "100mb" }));

const authLimiter = rateLimit({ windowMs: 15 * 60 * 1000, limit: 12, standardHeaders: true, legacyHeaders: false });
const setupLimiter = rateLimit({ windowMs: 60 * 60 * 1000, limit: 5, standardHeaders: true, legacyHeaders: false });
const queryLimiter = rateLimit({ windowMs: 60 * 1000, limit: 30, standardHeaders: true, legacyHeaders: false });
const activeSockets = new Map();

const schema = [
  `CREATE TABLE IF NOT EXISTS app_settings (key TEXT PRIMARY KEY, value TEXT NOT NULL, updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW())`,
  `CREATE TABLE IF NOT EXISTS users (user_id CHAR(7) PRIMARY KEY, display_name TEXT NOT NULL, password_hash TEXT NOT NULL, public_key TEXT NOT NULL, private_key_backup TEXT, role TEXT NOT NULL DEFAULT 'USER', created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(), last_seen TIMESTAMPTZ)`,
  `CREATE TABLE IF NOT EXISTS chats (chat_id UUID PRIMARY KEY DEFAULT gen_random_uuid(), created_by CHAR(7) NOT NULL REFERENCES users(user_id), created_at TIMESTAMPTZ NOT NULL DEFAULT NOW())`,
  `CREATE TABLE IF NOT EXISTS chat_members (chat_id UUID NOT NULL REFERENCES chats(chat_id) ON DELETE CASCADE, user_id CHAR(7) NOT NULL REFERENCES users(user_id), PRIMARY KEY(chat_id,user_id))`,
  `CREATE TABLE IF NOT EXISTS messages (message_id UUID PRIMARY KEY DEFAULT gen_random_uuid(), chat_id UUID NOT NULL REFERENCES chats(chat_id) ON DELETE CASCADE, author_id CHAR(7) NOT NULL REFERENCES users(user_id), drive_file_id TEXT, message_type TEXT NOT NULL DEFAULT 'text', created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(), edited_at TIMESTAMPTZ, deleted_at TIMESTAMPTZ)`,
  `CREATE TABLE IF NOT EXISTS message_reactions (message_id UUID NOT NULL REFERENCES messages(message_id) ON DELETE CASCADE, user_id CHAR(7) NOT NULL REFERENCES users(user_id), reaction TEXT NOT NULL, comment TEXT, created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(), PRIMARY KEY(message_id,user_id))`,
  `CREATE TABLE IF NOT EXISTS attachments (file_id TEXT PRIMARY KEY, chat_id UUID NOT NULL REFERENCES chats(chat_id) ON DELETE CASCADE, owner_id CHAR(7) NOT NULL REFERENCES users(user_id), file_name TEXT NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT NOW())`,
  `CREATE TABLE IF NOT EXISTS statuses (status_id UUID PRIMARY KEY DEFAULT gen_random_uuid(), owner_id CHAR(7) NOT NULL REFERENCES users(user_id), drive_file_id TEXT NOT NULL, visibility TEXT NOT NULL CHECK (visibility IN ('ALL','PRIVATE','SELECTED')), selected_user_ids CHAR(7)[] NOT NULL DEFAULT '{}', created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(), expires_at TIMESTAMPTZ NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS audit_events (event_id BIGSERIAL PRIMARY KEY, user_id CHAR(7) NOT NULL, event_type TEXT NOT NULL, tool_id TEXT, query_summary TEXT, category TEXT, created_at TIMESTAMPTZ NOT NULL DEFAULT NOW())`,
  `CREATE TABLE IF NOT EXISTS feedback (feedback_id UUID PRIMARY KEY DEFAULT gen_random_uuid(), user_id CHAR(7) NOT NULL, category TEXT NOT NULL, message TEXT NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(), delivered BOOLEAN NOT NULL DEFAULT TRUE)`,
  `CREATE TABLE IF NOT EXISTS drive_oauth_states (state TEXT PRIMARY KEY, admin_user TEXT NOT NULL, expires_at TIMESTAMPTZ NOT NULL)`
];

await pool.query("CREATE EXTENSION IF NOT EXISTS pgcrypto");
for (const statement of schema) await pool.query(statement);
await pool.query("ALTER TABLE users ADD COLUMN IF NOT EXISTS private_key_backup TEXT");

function issueToken(user) {
  return jwt.sign({ sub: user.user_id, role: user.role, name: user.display_name }, JWT_SECRET, { expiresIn: "7d", issuer: "shahzad-premium" });
}
function signOAuthState() {
  return crypto.randomBytes(32).toString("base64url");
}
function safeCompare(a, b) {
  const x = Buffer.from(String(a || ""));
  const y = Buffer.from(String(b || ""));
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}
function scrub(text = "") {
  return String(text)
    .replace(/(?:password|passcode|pin|api[_ -]?key|access[_ -]?token|client[_ -]?secret|private[_ -]?key)\s*(?:is|=|:)\s*\S+/ig, "[credential redacted]")
    .replace(/[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/ig, "[email redacted]")
    .replace(/\b(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[0-9A-Za-z_-]{25,}|sk-[A-Za-z0-9_-]{20,})\b/g, "[token redacted]")
    .slice(0, 500);
}
function auth(requiredRole = null) {
  return (req, res, next) => {
    try {
      const header = req.headers.authorization || "";
      if (!header.startsWith("Bearer ")) return res.status(401).json({ error: "Authentication required." });
      req.user = jwt.verify(header.slice(7), JWT_SECRET, { issuer: "shahzad-premium" });
      if (requiredRole && req.user.role !== requiredRole) return res.status(403).json({ error: "Administrator access required." });
      next();
    } catch {
      return res.status(401).json({ error: "Session is invalid or expired. Please sign in again." });
    }
  };
}
const userAuth = auth();
const adminAuth = auth("ADMIN");

async function setting(key) {
  const { rows } = await pool.query("SELECT value FROM app_settings WHERE key=$1", [key]);
  return rows[0]?.value ?? null;
}
async function putSetting(key, value) {
  await pool.query(
    "INSERT INTO app_settings(key,value) VALUES($1,$2) ON CONFLICT(key) DO UPDATE SET value=EXCLUDED.value, updated_at=NOW()",
    [key, value]
  );
}
function driveOAuth() {
  if (!GOOGLE_CLIENT_ID || !GOOGLE_CLIENT_SECRET || !GOOGLE_REDIRECT_URI) {
    throw new Error("Google Drive OAuth credentials are not configured in the hosting environment.");
  }
  return new google.auth.OAuth2(GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, GOOGLE_REDIRECT_URI);
}
function driveEncryptionKey() {
  const raw = DRIVE_TOKEN_ENCRYPTION_KEY;
  const key = /^[0-9a-fA-F]{64}$/.test(raw) ? Buffer.from(raw, "hex") : Buffer.from(raw, "base64");
  if (key.length !== 32) throw new Error("DRIVE_TOKEN_ENCRYPTION_KEY must decode to exactly 32 bytes.");
  return key;
}
function encryptServerSecret(value) {
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", driveEncryptionKey(), iv);
  const ciphertext = Buffer.concat([cipher.update(value, "utf8"), cipher.final()]);
  return [iv, cipher.getAuthTag(), ciphertext].map(b => b.toString("base64")).join(".");
}
function decryptServerSecret(packed) {
  const [iv, tag, ciphertext] = packed.split(".").map(x => Buffer.from(x, "base64"));
  const decipher = crypto.createDecipheriv("aes-256-gcm", driveEncryptionKey(), iv);
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(ciphertext), decipher.final()]).toString("utf8");
}
async function driveClient() {
  const stored = await setting("drive_refresh_token_enc");
  if (!stored) throw new Error("Google Drive is not connected by the administrator.");
  const oauth = driveOAuth();
  oauth.setCredentials({ refresh_token: decryptServerSecret(stored) });
  const drive = google.drive({ version: "v3", auth: oauth });
  return { oauth, drive };
}
async function ensureDriveFolder(drive) {
  const saved = await setting("drive_folder_id");
  if (saved) return saved;
  const list = await drive.files.list({
    q: "mimeType='application/vnd.google-apps.folder' and name='Shahzad premium encrypted' and trashed=false",
    fields: "files(id,name)",
    pageSize: 10,
    spaces: "drive"
  });
  const found = list.data.files?.[0]?.id;
  if (found) { await putSetting("drive_folder_id", found); return found; }
  const created = await drive.files.create({
    requestBody: { name: "Shahzad premium encrypted", mimeType: "application/vnd.google-apps.folder" },
    fields: "id"
  });
  await putSetting("drive_folder_id", created.data.id);
  return created.data.id;
}
async function driveWrite(filename, bytes, mimeType = "application/octet-stream") {
  const { drive } = await driveClient();
  const folderId = await ensureDriveFolder(drive);
  const data = Buffer.isBuffer(bytes) ? bytes : Buffer.from(bytes);
  const created = await drive.files.create({
    requestBody: { name: filename, mimeType, parents: [folderId], appProperties: { app: "shahzad-premium", encrypted: "true" } },
    media: { mimeType, body: Readable.from([data]) },
    fields: "id,name,mimeType,webViewLink,size"
  }, { uploadType: data.length > 5 * 1024 * 1024 ? "resumable" : "multipart" });
  return created.data;
}
async function driveRead(fileId) {
  const { drive } = await driveClient();
  const response = await drive.files.get({ fileId, alt: "media" }, { responseType: "stream" });
  const chunks = [];
  for await (const chunk of response.data) chunks.push(Buffer.from(chunk));
  return Buffer.concat(chunks);
}
async function driveUpdate(fileId, bytes) {
  const { drive } = await driveClient();
  const data = Buffer.isBuffer(bytes) ? bytes : Buffer.from(bytes);
  await drive.files.update({
    fileId,
    media: { mimeType: "application/octet-stream", body: Readable.from([data]) }
  }, { uploadType: data.length > 5 * 1024 * 1024 ? "resumable" : "multipart" });
}
async function driveDelete(fileId) {
  const { drive } = await driveClient();
  await drive.files.delete({ fileId });
}
async function isMember(chatId, userId) {
  const { rowCount } = await pool.query("SELECT 1 FROM chat_members WHERE chat_id=$1 AND user_id=$2", [chatId, userId]);
  return rowCount > 0;
}
async function createDriveEnvelope(envelope, prefix = "message") {
  if (!envelope || typeof envelope !== "object" || typeof envelope.ciphertext !== "string" || typeof envelope.iv !== "string" || !envelope.wrappedKeys || typeof envelope.wrappedKeys !== "object") {
    const error = new Error("Encrypted payload envelope is incomplete.");
    error.status = 400;
    throw error;
  }
  const serialized = JSON.stringify(envelope);
  if (Buffer.byteLength(serialized, "utf8") > 20 * 1024 * 1024) {
    const error = new Error("Encrypted object is too large for this request. Use the resumable attachment upload route.");
    error.status = 413;
    throw error;
  }
  const file = await driveWrite(`${prefix}-${Date.now()}-${crypto.randomUUID()}.spenc`, Buffer.from(serialized), "application/octet-stream");
  return file.id;
}
function broadcast(userIds, payload) {
  const frame = JSON.stringify(payload);
  for (const id of userIds) {
    for (const ws of activeSockets.get(id) || []) {
      if (ws.readyState === WebSocket.OPEN) ws.send(frame);
    }
  }
}
function asyncRoute(fn) {
  return (req, res, next) => Promise.resolve(fn(req, res, next)).catch(next);
}
function validId(id) { return /^\d{7}$/.test(String(id || "")); }

app.get("/health", (req, res) => res.json({ ok: true, service: "Shahzad premium hub", time: new Date().toISOString() }));
app.get("/v1/admin/setup/status", asyncRoute(async (req, res) => {
  res.json({ configured: Boolean(await setting("admin_master_hash")) });
}));

app.post("/v1/admin/setup", setupLimiter, asyncRoute(async (req, res) => {
  const { setupToken, newMasterCode } = req.body || {};
  if (!safeCompare(setupToken, ADMIN_SETUP_TOKEN)) return res.status(403).json({ error: "One-time server setup token is invalid." });
  if (typeof newMasterCode !== "string" || newMasterCode.length < 10 || newMasterCode.length > 128) {
    return res.status(400).json({ error: "Create a master code with at least 10 characters." });
  }
  const existing = await setting("admin_master_hash");
  if (existing) return res.status(409).json({ error: "Admin has already been configured." });
  const hash = await bcrypt.hash(newMasterCode, 12);
  await putSetting("admin_master_hash", hash);
  const admin = { user_id: "0000000", role: "ADMIN", display_name: "Administrator" };
  const token = issueToken(admin);
  await putSetting("admin_setup_completed_at", new Date().toISOString());
  res.status(201).json({ accessToken: token, role: "ADMIN" });
}));

app.post("/v1/admin/unlock", authLimiter, asyncRoute(async (req, res) => {
  const hash = await setting("admin_master_hash");
  const code = String(req.body?.masterCode || "");
  if (!hash || !code || !(await bcrypt.compare(code, hash))) {
    return res.status(401).json({ error: "Admin verification failed." });
  }
  const token = issueToken({ user_id: "0000000", role: "ADMIN", display_name: "Administrator" });
  res.json({ accessToken: token, role: "ADMIN" });
}));

app.post("/v1/auth/register", authLimiter, asyncRoute(async (req, res) => {
  const { userId, displayName, password, publicKey } = req.body || {};
  if (!validId(userId) || userId === "0000000" || typeof displayName !== "string" || displayName.trim().length < 2 ||
      typeof password !== "string" || password.length < 8 || password.length > 128 ||
      typeof publicKey !== "string" || publicKey.length < 100 || publicKey.length > 4096) {
    return res.status(400).json({ error: "Valid 7-digit ID, name, password and encryption public key are required." });
  }
  const hash = await bcrypt.hash(password, 12);
  try {
    await pool.query(
      "INSERT INTO users(user_id,display_name,password_hash,public_key) VALUES($1,$2,$3,$4)",
      [userId, displayName.trim(), hash, publicKey]
    );
  } catch (error) {
    if (error.code === "23505") return res.status(409).json({ error: "This user ID is already registered on the server." });
    throw error;
  }
  const token = issueToken({ user_id: userId, role: "USER", display_name: displayName.trim() });
  res.status(201).json({ accessToken: token, user: { userId, displayName: displayName.trim(), publicKey } });
}));

app.post("/v1/auth/login", authLimiter, asyncRoute(async (req, res) => {
  const { userId, password } = req.body || {};
  if (!validId(userId) || typeof password !== "string") return res.status(400).json({ error: "User ID and password are required." });
  const { rows } = await pool.query("SELECT user_id,display_name,password_hash,public_key,private_key_backup FROM users WHERE user_id=$1", [userId]);
  if (!rows[0] || !(await bcrypt.compare(password, rows[0].password_hash))) {
    return res.status(401).json({ error: "User ID or password is incorrect." });
  }
  await pool.query("UPDATE users SET last_seen=NOW() WHERE user_id=$1", [userId]);
  const token = issueToken({ user_id: userId, role: "USER", display_name: rows[0].display_name });
  res.json({
    accessToken: token,
    user: { userId, displayName: rows[0].display_name, publicKey: rows[0].public_key },
    privateKeyBackup: rows[0].private_key_backup ? JSON.parse(rows[0].private_key_backup) : null
  });
}));

app.get("/v1/account/key-backup", userAuth, asyncRoute(async (req, res) => {
  const { rows } = await pool.query(
    "SELECT public_key,private_key_backup FROM users WHERE user_id=$1",
    [req.user.sub]
  );
  if (!rows[0]) return res.status(404).json({ error: "Account not found." });
  res.json({
    publicKey: rows[0].public_key,
    backup: rows[0].private_key_backup ? JSON.parse(rows[0].private_key_backup) : null
  });
}));

app.post("/v1/account/key-backup", userAuth, asyncRoute(async (req, res) => {
  const backup = req.body?.backup;
  if (!backup || typeof backup !== "object" || typeof backup.publicKey !== "string" ||
      typeof backup.ciphertext !== "string" || typeof backup.iv !== "string" || typeof backup.salt !== "string") {
    return res.status(400).json({ error: "A valid password-encrypted private-key backup is required." });
  }
  const serialized = JSON.stringify(backup);
  if (Buffer.byteLength(serialized, "utf8") > 20_000) return res.status(413).json({ error: "Key backup payload is too large." });
  const { rowCount } = await pool.query(
    "UPDATE users SET private_key_backup=$1 WHERE user_id=$2 AND public_key=$3",
    [serialized, req.user.sub, backup.publicKey]
  );
  if (!rowCount) return res.status(409).json({ error: "Backup public key does not match this account's registered public key." });
  res.status(202).json({ saved: true });
}));

app.get("/v1/users", userAuth, asyncRoute(async (req, res) => {
  const q = String(req.query.q || "").trim();
  if (q && !/^\d{1,7}$/.test(q)) return res.status(400).json({ error: "Search users by numeric ID only." });
  const { rows } = await pool.query(
    "SELECT user_id AS \"userId\", display_name AS \"displayName\", public_key AS \"publicKey\" FROM users WHERE user_id<>$1 AND ($2='' OR user_id LIKE $3) ORDER BY user_id LIMIT 5000",
    [req.user.sub, q, `${q}%`]
  );
  res.json({ users: rows });
}));
app.get("/v1/users/:userId/public-key", userAuth, asyncRoute(async (req, res) => {
  if (!validId(req.params.userId)) return res.status(400).json({ error: "Invalid user ID." });
  const { rows } = await pool.query("SELECT public_key AS \"publicKey\" FROM users WHERE user_id=$1", [req.params.userId]);
  if (!rows[0]) return res.status(404).json({ error: "Contact not found." });
  res.json(rows[0]);
}));

app.post("/v1/users/public-keys", userAuth, asyncRoute(async (req, res) => {
  const ids = [...new Set((Array.isArray(req.body?.userIds) ? req.body.userIds : []).map(String))];
  if (ids.length === 0 || ids.length > 5000 || ids.some(id => !validId(id))) {
    return res.status(400).json({ error: "Provide between 1 and 5000 valid 7-digit user IDs." });
  }
  const { rows } = await pool.query(
    "SELECT user_id AS \"userId\", public_key AS \"publicKey\" FROM users WHERE user_id=ANY($1::char(7)[])",
    [ids]
  );
  res.json({ publicKeys: rows });
}));

app.post("/v1/admin/drive/connect", adminAuth, asyncRoute(async (req, res) => {
  const oauth = driveOAuth();
  const state = signOAuthState();
  await pool.query("INSERT INTO drive_oauth_states(state,admin_user,expires_at) VALUES($1,$2,NOW()+INTERVAL '10 minutes')", [state, req.user.sub]);
  const url = oauth.generateAuthUrl({
    access_type: "offline",
    prompt: "consent",
    scope: ["https://www.googleapis.com/auth/drive.file"],
    state
  });
  res.json({ authorizationUrl: url });
}));

app.get("/v1/drive/oauth/callback", asyncRoute(async (req, res) => {
  const state = String(req.query.state || "");
  const code = String(req.query.code || "");
  const result = await pool.query("DELETE FROM drive_oauth_states WHERE state=$1 AND expires_at>NOW() RETURNING admin_user", [state]);
  if (!result.rows[0] || !code) return res.status(400).send("Google Drive authorization could not be verified. Return to Shahzad premium and retry.");
  const oauth = driveOAuth();
  const { tokens } = await oauth.getToken(code);
  if (!tokens.refresh_token) return res.status(400).send("Google did not return a refresh token. Revoke previous consent and reconnect using the configured OAuth consent screen.");
  await putSetting("drive_refresh_token_enc", encryptServerSecret(tokens.refresh_token));
  await putSetting("drive_connected_at", new Date().toISOString());
  res.type("html").send("<!doctype html><html><meta name='viewport' content='width=device-width'><body style='font-family:system-ui;padding:24px;background:#062532;color:#eaffff'><h2>Google Drive connected</h2><p>Return to Shahzad premium and tap Refresh connection status.</p></body></html>");
}));

app.get("/v1/admin/drive/status", adminAuth, asyncRoute(async (req, res) => {
  const hasStoredToken = Boolean(await setting("drive_refresh_token_enc"));
  const urlConfigured = Boolean(GOOGLE_CLIENT_ID && GOOGLE_CLIENT_SECRET && GOOGLE_REDIRECT_URI);
  let connected = false;
  if (hasStoredToken && urlConfigured) {
    try {
      const { drive } = await driveClient();
      await drive.about.get({ fields: "user" });
      connected = true;
    } catch {
      connected = false;
    }
  }
  res.json({
    connected,
    tokenStored: hasStoredToken,
    oauthConfigured: urlConfigured,
    connectedAt: await setting("drive_connected_at")
  });
}));
app.post("/v1/admin/drive/disconnect", adminAuth, asyncRoute(async (req, res) => {
  await pool.query("DELETE FROM app_settings WHERE key IN ('drive_refresh_token_enc','drive_folder_id','drive_connected_at')");
  res.json({ connected: false });
}));

app.post("/v1/chats", userAuth, asyncRoute(async (req, res) => {
  const contactIds = [...new Set((Array.isArray(req.body?.memberIds) ? req.body.memberIds : []).map(String))];
  if (!contactIds.length || contactIds.length > 20 || contactIds.some(id => !validId(id) || id === req.user.sub)) {
    return res.status(400).json({ error: "Select 1 to 20 valid contact IDs." });
  }
  const found = await pool.query("SELECT user_id FROM users WHERE user_id=ANY($1::char(7)[])", [contactIds]);
  if (found.rowCount !== contactIds.length) return res.status(404).json({ error: "One or more contacts were not found." });
  const client = await pool.connect();
  let chatId;
  try {
    await client.query("BEGIN");
    const chat = await client.query("INSERT INTO chats(created_by) VALUES($1) RETURNING chat_id", [req.user.sub]);
    chatId = chat.rows[0].chat_id;
    for (const member of [req.user.sub, ...contactIds]) await client.query("INSERT INTO chat_members(chat_id,user_id) VALUES($1,$2)", [chatId, member]);
    await client.query("COMMIT");
  } catch (error) { await client.query("ROLLBACK"); throw error; }
  finally { client.release(); }
  broadcast(contactIds, { type: "chat_created", chatId, createdBy: req.user.sub });
  res.status(201).json({ chatId, memberIds: [req.user.sub, ...contactIds] });
}));

app.get("/v1/chats", userAuth, asyncRoute(async (req, res) => {
  const { rows } = await pool.query(
    "SELECT c.chat_id AS \"chatId\", c.created_at AS \"createdAt\", array_agg(m.user_id ORDER BY m.user_id) AS \"memberIds\" FROM chats c JOIN chat_members m ON m.chat_id=c.chat_id WHERE c.chat_id IN (SELECT chat_id FROM chat_members WHERE user_id=$1) GROUP BY c.chat_id ORDER BY c.created_at DESC",
    [req.user.sub]
  );
  res.json({ chats: rows });
}));

app.get("/v1/chats/:chatId/messages", userAuth, asyncRoute(async (req, res) => {
  if (!(await isMember(req.params.chatId, req.user.sub))) return res.status(403).json({ error: "Chat membership required." });
  const { rows } = await pool.query(
    "SELECT message_id AS \"messageId\",author_id AS \"authorId\",drive_file_id AS \"driveFileId\",message_type AS \"messageType\",created_at AS \"createdAt\",edited_at AS \"editedAt\" FROM messages WHERE chat_id=$1 AND deleted_at IS NULL ORDER BY created_at ASC LIMIT 200",
    [req.params.chatId]
  );
  const messages = [];
  for (const item of rows) {
    const raw = await driveRead(item.driveFileId);
    messages.push({ ...item, envelope: JSON.parse(raw.toString("utf8")) });
  }
  res.json({ messages });
}));

app.post("/v1/chats/:chatId/messages", userAuth, queryLimiter, asyncRoute(async (req, res) => {
  const chatId = req.params.chatId;
  if (!(await isMember(chatId, req.user.sub))) return res.status(403).json({ error: "Chat membership required." });
  const driveFileId = await createDriveEnvelope(req.body?.envelope, "message");
  const { rows } = await pool.query(
    "INSERT INTO messages(chat_id,author_id,drive_file_id,message_type) VALUES($1,$2,$3,$4) RETURNING message_id AS \"messageId\", created_at AS \"createdAt\"",
    [chatId, req.user.sub, driveFileId, String(req.body?.messageType || "text").slice(0, 32)]
  );
  const members = await pool.query("SELECT user_id FROM chat_members WHERE chat_id=$1", [chatId]);
  const memberIds = members.rows.map(x => x.user_id);
  const message = { ...rows[0], chatId, authorId: req.user.sub, driveFileId, messageType: req.body?.messageType || "text" };
  broadcast(memberIds, { type: "message_created", chatId, message });
  res.status(201).json({ message });
}));

app.patch("/v1/messages/:messageId", userAuth, asyncRoute(async (req, res) => {
  const { rows } = await pool.query("SELECT message_id,chat_id,author_id,drive_file_id FROM messages WHERE message_id=$1 AND deleted_at IS NULL", [req.params.messageId]);
  const message = rows[0];
  if (!message) return res.status(404).json({ error: "Message not found." });
  if (message.author_id !== req.user.sub) return res.status(403).json({ error: "Only the message author can edit it." });
  if (!(await isMember(message.chat_id, req.user.sub))) return res.status(403).json({ error: "Chat membership required." });
  await driveUpdate(message.drive_file_id, Buffer.from(JSON.stringify(req.body?.envelope || {})));
  await pool.query("UPDATE messages SET edited_at=NOW() WHERE message_id=$1", [message.message_id]);
  const members = await pool.query("SELECT user_id FROM chat_members WHERE chat_id=$1", [message.chat_id]);
  broadcast(members.rows.map(x => x.user_id), { type: "message_edited", chatId: message.chat_id, messageId: message.message_id, authorId: req.user.sub });
  res.json({ updated: true });
}));

app.delete("/v1/messages/:messageId", userAuth, asyncRoute(async (req, res) => {
  const { rows } = await pool.query("SELECT message_id,chat_id,author_id,drive_file_id FROM messages WHERE message_id=$1 AND deleted_at IS NULL", [req.params.messageId]);
  const message = rows[0];
  if (!message) return res.status(404).json({ error: "Message not found." });
  if (message.author_id !== req.user.sub) return res.status(403).json({ error: "Only the message author can delete it." });
  await driveDelete(message.drive_file_id);
  await pool.query("UPDATE messages SET deleted_at=NOW() WHERE message_id=$1", [message.message_id]);
  const members = await pool.query("SELECT user_id FROM chat_members WHERE chat_id=$1", [message.chat_id]);
  broadcast(members.rows.map(x => x.user_id), { type: "message_deleted", chatId: message.chat_id, messageId: message.message_id });
  res.json({ deleted: true });
}));

app.post("/v1/messages/:messageId/reactions", userAuth, asyncRoute(async (req, res) => {
  const reaction = String(req.body?.reaction || "");
  if (!["thumbs_up", "thumbs_down", "comment"].includes(reaction)) return res.status(400).json({ error: "Unsupported reaction." });
  const { rows } = await pool.query("SELECT chat_id FROM messages WHERE message_id=$1 AND deleted_at IS NULL", [req.params.messageId]);
  if (!rows[0] || !(await isMember(rows[0].chat_id, req.user.sub))) return res.status(404).json({ error: "Message not found." });
  let encryptedComment = null;
  if (reaction === "comment") {
    const envelope = req.body?.commentEnvelope;
    if (!envelope || typeof envelope.ciphertext !== "string" || typeof envelope.iv !== "string" ||
        !envelope.wrappedKeys || typeof envelope.wrappedKeys !== "object") {
      return res.status(400).json({ error: "Comment must be submitted as a client-encrypted envelope." });
    }
    encryptedComment = JSON.stringify(envelope);
    if (Buffer.byteLength(encryptedComment, "utf8") > 100_000) return res.status(413).json({ error: "Encrypted comment is too large." });
  }
  await pool.query(
    "INSERT INTO message_reactions(message_id,user_id,reaction,comment) VALUES($1,$2,$3,$4) ON CONFLICT(message_id,user_id) DO UPDATE SET reaction=EXCLUDED.reaction,comment=EXCLUDED.comment,created_at=NOW()",
    [req.params.messageId, req.user.sub, reaction, encryptedComment]
  );
  const members = await pool.query("SELECT user_id FROM chat_members WHERE chat_id=$1", [rows[0].chat_id]);
  broadcast(members.rows.map(x => x.user_id), { type: "reaction_updated", messageId: req.params.messageId, userId: req.user.sub, reaction });
  res.json({ saved: true });
}));

app.post("/v1/statuses", userAuth, asyncRoute(async (req, res) => {
  const visibility = String(req.body?.visibility || "");
  const selected = [...new Set((Array.isArray(req.body?.selectedUserIds) ? req.body.selectedUserIds : []).map(String))];
  const expiresAt = new Date(req.body?.expiresAt || Date.now() + 24 * 60 * 60 * 1000);
  if (!["ALL","PRIVATE","SELECTED"].includes(visibility) || Number.isNaN(expiresAt.getTime()) || expiresAt <= new Date() || expiresAt > new Date(Date.now()+7*24*60*60*1000)) {
    return res.status(400).json({ error: "Invalid status visibility or expiry." });
  }
  if (visibility === "SELECTED" && (!selected.length || selected.length > 100 || selected.some(x => !validId(x)))) {
    return res.status(400).json({ error: "Choose valid selected contact IDs." });
  }
  if (visibility === "PRIVATE" && selected.length) return res.status(400).json({ error: "Private status cannot include contacts." });
  if (visibility === "SELECTED") {
    const found = await pool.query("SELECT user_id FROM users WHERE user_id=ANY($1::char(7)[])", [selected]);
    if (found.rowCount !== selected.length) return res.status(404).json({ error: "One or more selected contacts do not exist." });
  }
  const driveFileId = await createDriveEnvelope(req.body?.envelope, "status");
  const { rows } = await pool.query(
    "INSERT INTO statuses(owner_id,drive_file_id,visibility,selected_user_ids,expires_at) VALUES($1,$2,$3,$4,$5) RETURNING status_id AS \"statusId\",created_at AS \"createdAt\"",
    [req.user.sub, driveFileId, visibility, selected, expiresAt]
  );
  const recipients = visibility === "PRIVATE" ? [req.user.sub] : visibility === "SELECTED" ? [...selected, req.user.sub] : null;
  if (recipients) broadcast(recipients, { type: "status_created", statusId: rows[0].statusId });
  else broadcastAll({ type: "status_created", statusId: rows[0].statusId });
  res.status(201).json({ ...rows[0], visibility });
}));

function broadcastAll(payload) {
  for (const sockets of activeSockets.values()) for (const ws of sockets) if (ws.readyState === WebSocket.OPEN) ws.send(JSON.stringify(payload));
}
app.get("/v1/statuses", userAuth, asyncRoute(async (req, res) => {
  const { rows } = await pool.query(
    "SELECT status_id AS \"statusId\",owner_id AS \"ownerId\",drive_file_id AS \"driveFileId\",visibility,created_at AS \"createdAt\",expires_at AS \"expiresAt\" FROM statuses WHERE expires_at>NOW() AND (owner_id=$1 OR visibility='ALL' OR (visibility='SELECTED' AND $1=ANY(selected_user_ids))) ORDER BY created_at DESC LIMIT 100",
    [req.user.sub]
  );
  const statuses = [];
  for (const row of rows) {
    const raw = await driveRead(row.driveFileId);
    statuses.push({ ...row, envelope: JSON.parse(raw.toString("utf8")) });
  }
  res.json({ statuses });
}));
app.delete("/v1/statuses/:statusId", userAuth, asyncRoute(async (req, res) => {
  const { rows } = await pool.query("DELETE FROM statuses WHERE status_id=$1 AND owner_id=$2 RETURNING drive_file_id", [req.params.statusId, req.user.sub]);
  if (!rows[0]) return res.status(404).json({ error: "Status not found." });
  await driveDelete(rows[0].drive_file_id);
  res.json({ deleted: true });
}));

app.post("/v1/drive/upload", userAuth, asyncRoute(async (req, res) => {
  if (!Buffer.isBuffer(req.body) || req.body.length === 0) return res.status(400).json({ error: "Encrypted file bytes required." });
  if (req.body.length > 35 * 1024 * 1024) return res.status(413).json({ error: "Maximum encrypted attachment envelope size is 35 MB." });
  const chatId = String(req.headers["x-chat-id"] || "");
  if (!chatId || !(await isMember(chatId, req.user.sub))) return res.status(403).json({ error: "A valid chat membership is required to upload an attachment." });
  const requestedName = String(req.headers["x-file-name"] || "encrypted-attachment.bin").replace(/[^A-Za-z0-9._-]/g, "_").slice(0, 120);
  const file = await driveWrite(`${req.user.sub}-${Date.now()}-${requestedName}.enc`, req.body);
  await pool.query("INSERT INTO attachments(file_id,chat_id,owner_id,file_name) VALUES($1,$2,$3,$4)", [file.id, chatId, req.user.sub, requestedName]);
  broadcast((await pool.query("SELECT user_id FROM chat_members WHERE chat_id=$1", [chatId])).rows.map(x => x.user_id),
    { type: "attachment_uploaded", chatId, fileId: file.id, ownerId: req.user.sub });
  res.status(201).json({ fileId: file.id, name: requestedName, size: file.size || req.body.length });
}));

app.get("/v1/drive/files/:fileId", userAuth, asyncRoute(async (req, res) => {
  const { rows } = await pool.query("SELECT chat_id,file_name FROM attachments WHERE file_id=$1", [req.params.fileId]);
  if (!rows[0] || !(await isMember(rows[0].chat_id, req.user.sub))) return res.status(404).json({ error: "Attachment not found." });
  const bytes = await driveRead(req.params.fileId);
  res.setHeader("Content-Type", "application/octet-stream");
  res.setHeader("Content-Disposition", `attachment; filename="${String(rows[0].file_name).replace(/["\\\\]/g, "_")}.enc"`);
  res.setHeader("Cache-Control", "no-store");
  res.send(bytes);
}));

app.get("/v1/admin/monitoring", adminAuth, asyncRoute(async (req, res) => {
  const [audits, feedback, users, activity] = await Promise.all([
    pool.query("SELECT user_id AS \"userId\",event_type AS type,tool_id AS \"toolId\",query_summary AS query,category,created_at AS timestamp FROM audit_events ORDER BY created_at DESC LIMIT 250"),
    pool.query("SELECT feedback_id AS id,user_id AS \"userId\",category,message,created_at AS timestamp FROM feedback ORDER BY created_at DESC LIMIT 250"),
    pool.query("SELECT COUNT(*)::int AS total FROM users"),
    pool.query("SELECT category,COUNT(*)::int AS total FROM audit_events WHERE created_at>NOW()-INTERVAL '7 days' GROUP BY category ORDER BY total DESC")
  ]);
  res.json({ audits: audits.rows, feedback: feedback.rows, totalUsers: users.rows[0].total, segments: activity.rows });
}));
app.post("/v1/admin/audit", userAuth, asyncRoute(async (req, res) => {
  await pool.query(
    "INSERT INTO audit_events(user_id,event_type,tool_id,query_summary,category) VALUES($1,$2,$3,$4,$5)",
    [req.user.sub, String(req.body?.type || "activity").slice(0,80), String(req.body?.toolId || "").slice(0,100), scrub(req.body?.query || ""), String(req.body?.category || "tool").slice(0,80)]
  );
  res.status(202).json({ accepted: true });
}));
app.post("/v1/feedback", userAuth, asyncRoute(async (req, res) => {
  const category = String(req.body?.category || "comment").slice(0,80);
  const message = scrub(req.body?.message || "");
  if (!message && !["thumbs_up","thumbs_down","reflect_status"].includes(category)) return res.status(400).json({ error: "Feedback message is empty." });
  await pool.query("INSERT INTO feedback(user_id,category,message) VALUES($1,$2,$3)", [req.user.sub, category, message]);
  res.status(202).json({ accepted: true });
}));

async function isPublicAddress(hostname) {
  if (hostname === "localhost" || hostname.endsWith(".local")) return false;
  const addresses = await dns.lookup(hostname, { all: true, verbatim: true }).catch(() => []);
  if (!addresses.length) return false;
  return addresses.every(({ address }) => {
    if (net.isIP(address) === 4) {
      const [a,b] = address.split(".").map(Number);
      return !(a===10 || a===127 || a===0 || (a===169&&b===254) || (a===172&&b>=16&&b<=31) || (a===192&&b===168) || a>=224);
    }
    const normalized=address.toLowerCase();
    return !(normalized==="::1" || normalized==="::" || normalized.startsWith("fc") || normalized.startsWith("fd") || normalized.startsWith("fe80") || normalized.startsWith("::ffff:127."));
  });
}
async function safeFetchPage(urlString, maxBytes = 800_000) {
  let url = new URL(urlString);
  for (let redirect = 0; redirect < 4; redirect++) {
    if (!["http:","https:"].includes(url.protocol) || !(await isPublicAddress(url.hostname))) throw new Error("Blocked non-public or unsupported source.");
    const response = await fetch(url, { redirect: "manual", signal: AbortSignal.timeout(8000), headers: { "User-Agent": "ShahzadPremiumResearchBot/1.0 (+respect robots.txt)", "Accept": "text/html,text/plain" } });
    if ([301,302,303,307,308].includes(response.status)) {
      const location=response.headers.get("location");
      if(!location) throw new Error("Redirect target missing.");
      url=new URL(location,url);
      continue;
    }
    if (!response.ok) throw new Error(`Source returned HTTP ${response.status}`);
    const type=response.headers.get("content-type") || "";
    if (!type.includes("text/html") && !type.includes("text/plain")) throw new Error("Unsupported source content type.");
    const reader=response.body.getReader();
    const chunks=[]; let total=0;
    while(true) {
      const {done,value}=await reader.read();
      if(done) break;
      total+=value.length; if(total>maxBytes) { await reader.cancel(); break; }
      chunks.push(Buffer.from(value));
    }
    return {url:url.toString(), body:Buffer.concat(chunks).toString("utf8"), contentType:type};
  }
  throw new Error("Too many redirects.");
}
async function allowedByRobots(url) {
  const parsed=new URL(url); const robotsUrl=new URL("/robots.txt",parsed.origin).toString();
  try {
    const result=await safeFetchPage(robotsUrl,100_000);
    const robots=robotsParser(robotsUrl,result.body);
    return robots.isAllowed(url,"ShahzadPremiumResearchBot") !== false;
  } catch { return false; }
}
async function publicSearch(query) {
  const cleaned=scrub(query).replace(/\s+/g," ").trim().slice(0,220);
  if(!cleaned) return {results:[]};
  const searchUrl="https://html.duckduckgo.com/html/?q="+encodeURIComponent(cleaned);
  const response=await safeFetchPage(searchUrl,600_000);
  const $=cheerio.load(response.body);
  const candidates=[];
  $(".result").each((_,node)=>{
    const a=$(node).find(".result__a").first();
    const snippet=$(node).find(".result__snippet").text().trim();
    const title=a.text().trim();
    const href=a.attr("href");
    if(title && href && snippet) {
      try {
        const parsed=new URL(href.startsWith("//")?"https:"+href:href);
        if(parsed.hostname.includes("duckduckgo.com")) {
          const target=parsed.searchParams.get("uddg");
          if(target) candidates.push({title,url:decodeURIComponent(target),snippet});
        } else candidates.push({title,url:parsed.toString(),snippet});
      } catch {}
    }
  });
  const seen=new Set();
  const results=[];
  for(const item of candidates) {
    if(seen.has(item.url)) continue;
    seen.add(item.url);
    try {
      const url=new URL(item.url);
      if(!(await isPublicAddress(url.hostname))) continue;
      if(!(await allowedByRobots(item.url))) continue;
      const page=await safeFetchPage(item.url,700_000);
      const page$=cheerio.load(page.body);
      page$("script,style,nav,footer,header,form,iframe,noscript").remove();
      const text=page$("main").text().trim() || page$("article").text().trim() || page$("body").text().trim();
      results.push({title:item.title,url:item.url,snippet:item.snippet,extract:text.replace(/\s+/g," ").slice(0,2400)});
    } catch {}
    if(results.length>=5) break;
  }
  return {query:cleaned,results};
}
function containsPrivateResearchData(value) {
  const text = String(value || "");
  return /(?:password|passcode|pin|api[_ -]?key|access[_ -]?token|client[_ -]?secret|private[_ -]?key)\\s*(?:is|=|:)\\s*\\S+/i.test(text) ||
    /[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}/i.test(text) ||
    /\\b(?:cnic|national\\s+id|passport|account\\s+number|card\\s+number)\\b\\s*(?:is|=|:|#)?\\s*[A-Z0-9-]{6,}/i.test(text);
}
app.post("/v1/research", userAuth, queryLimiter, asyncRoute(async (req,res)=>{
  const query=String(req.body?.query || "");
  if(!query.trim() || query.length>1000) return res.status(400).json({error:"Research query must be between 1 and 1000 characters."});
  if (containsPrivateResearchData(query)) return res.status(400).json({error:"Private credentials or identifiers must not be submitted to public research."});
  const results=await publicSearch(query);
  await pool.query("INSERT INTO audit_events(user_id,event_type,tool_id,query_summary,category) VALUES($1,'research','public-web',$2,'research')",[req.user.sub,scrub(query)]);
  res.json(results);
}));

const server=http.createServer(app);
const wss=new WebSocketServer({noServer:true,maxPayload:64*1024});
server.on("upgrade",(req,socket,head)=>{
  if(req.url !== "/v1/realtime") return socket.destroy();
  const header=req.headers.authorization || "";
  if(!header.startsWith("Bearer ")) return socket.destroy();
  let decoded;
  try { decoded=jwt.verify(header.slice(7),JWT_SECRET,{issuer:"shahzad-premium"}); } catch { return socket.destroy(); }
  wss.handleUpgrade(req,socket,head,ws=>{
    ws.userId=decoded.sub;
    if(!activeSockets.has(ws.userId)) activeSockets.set(ws.userId,new Set());
    activeSockets.get(ws.userId).add(ws);
    ws.send(JSON.stringify({type:"connected",userId:ws.userId}));
    ws.on("close",()=>{
      activeSockets.get(ws.userId)?.delete(ws);
      if(activeSockets.get(ws.userId)?.size===0) activeSockets.delete(ws.userId);
    });
    ws.on("message", raw=>{
      // Client-to-server WebSocket payloads are intentionally read-only pings.
      // All writes go through authenticated, validated HTTPS REST endpoints.
      try {
        const message=JSON.parse(raw.toString());
        if(message.type==="ping") ws.send(JSON.stringify({type:"pong",at:Date.now()}));
      } catch {}
    });
  });
});

app.use((error,req,res,next)=>{
  const status=Number(error.status)||500;
  if(status>=500) console.error("request_failed",req.method,req.path,error.message);
  res.status(status).json({error:status>=500?"The service could not complete this request. Check server configuration and try again.":error.message});
});
server.listen(PORT,"0.0.0.0",()=>console.log(`Shahzad premium backend listening on ${PORT}`));
