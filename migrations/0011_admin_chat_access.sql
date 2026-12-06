-- Admin chat-access public key registry and append-only content-access audit records.
CREATE TABLE IF NOT EXISTS admin_chat_keys (
  key_id TEXT PRIMARY KEY CHECK (key_id = 'admin'),
  public_key TEXT NOT NULL,
  fingerprint TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS admin_message_access_log (
  access_id TEXT PRIMARY KEY,
  admin_id TEXT NOT NULL,
  message_id TEXT,
  resource_id TEXT,
  action TEXT NOT NULL,
  accessed_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_admin_message_access_log_time ON admin_message_access_log(accessed_at DESC);
CREATE INDEX IF NOT EXISTS idx_admin_message_access_log_message ON admin_message_access_log(message_id, accessed_at DESC);
INSERT OR IGNORE INTO d1_migrations(name) VALUES('0011_admin_chat_access.sql');
