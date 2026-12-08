-- Chat & Community runtime support: presence, block list and message expiry.
-- Additive only; existing message ciphertext and user data are preserved.
ALTER TABLE messages ADD COLUMN expires_at TEXT;

CREATE TABLE IF NOT EXISTS chat_presence (
  chat_id TEXT NOT NULL REFERENCES chats(chat_id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  typing_until TEXT,
  online_until TEXT,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(chat_id,user_id)
);
CREATE INDEX IF NOT EXISTS idx_chat_presence_expiry ON chat_presence(chat_id,online_until,typing_until);

CREATE TABLE IF NOT EXISTS blocked_users (
  blocker_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  blocked_user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(blocker_id,blocked_user_id),
  CHECK(blocker_id <> blocked_user_id)
);
CREATE INDEX IF NOT EXISTS idx_blocked_users_target ON blocked_users(blocked_user_id);
