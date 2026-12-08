-- Admin replies are separate from user-authored messages because the Admin identity
-- intentionally has no VIP user_id and must never be inserted into users/chat_members.
CREATE TABLE IF NOT EXISTS admin_chat_replies (
  reply_id TEXT PRIMARY KEY,
  chat_id TEXT NOT NULL REFERENCES chats(chat_id) ON DELETE CASCADE,
  admin_id TEXT NOT NULL,
  envelope_json TEXT NOT NULL,
  message_type TEXT NOT NULL DEFAULT 'text',
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted_at TEXT,
  expires_at TEXT
);
CREATE INDEX IF NOT EXISTS idx_admin_chat_replies_chat_time
  ON admin_chat_replies(chat_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_admin_chat_replies_time
  ON admin_chat_replies(created_at DESC);
INSERT OR IGNORE INTO d1_migrations(name) VALUES('0021_admin_chat_replies.sql');
