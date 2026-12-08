-- Additive Chat & Community metadata, channels and per-user feature state.
-- Existing chats, members, messages and encrypted envelopes are not modified.
CREATE TABLE IF NOT EXISTS chat_metadata (
  chat_id TEXT PRIMARY KEY REFERENCES chats(chat_id) ON DELETE CASCADE,
  chat_type TEXT NOT NULL DEFAULT 'DIRECT' CHECK(chat_type IN ('DIRECT','GROUP')),
  display_name TEXT NOT NULL DEFAULT '',
  icon TEXT NOT NULL DEFAULT '👥',
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS channels (
  channel_id TEXT PRIMARY KEY,
  owner_id TEXT NOT NULL REFERENCES users(user_id),
  name TEXT NOT NULL,
  description TEXT NOT NULL DEFAULT '',
  icon TEXT NOT NULL DEFAULT '📢',
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS channel_members (
  channel_id TEXT NOT NULL REFERENCES channels(channel_id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  role TEXT NOT NULL DEFAULT 'SUBSCRIBER' CHECK(role IN ('OWNER','ADMIN','SUBSCRIBER')),
  joined_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(channel_id,user_id)
);
CREATE INDEX IF NOT EXISTS idx_channel_members_user ON channel_members(user_id,joined_at);
CREATE TABLE IF NOT EXISTS channel_posts (
  post_id TEXT PRIMARY KEY,
  channel_id TEXT NOT NULL REFERENCES channels(channel_id) ON DELETE CASCADE,
  author_id TEXT NOT NULL REFERENCES users(user_id),
  envelope_json TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted_at TEXT
);
CREATE INDEX IF NOT EXISTS idx_channel_posts_channel ON channel_posts(channel_id,created_at);
CREATE TABLE IF NOT EXISTS chat_user_settings (
  chat_id TEXT NOT NULL REFERENCES chats(chat_id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  pinned INTEGER NOT NULL DEFAULT 0,
  muted_until TEXT,
  locked INTEGER NOT NULL DEFAULT 0,
  disappearing_seconds INTEGER NOT NULL DEFAULT 0,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(chat_id,user_id)
);
CREATE TABLE IF NOT EXISTS message_user_states (
  message_id TEXT NOT NULL REFERENCES messages(message_id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  read_at TEXT,
  starred INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY(message_id,user_id)
);
CREATE INDEX IF NOT EXISTS idx_message_user_states_user ON message_user_states(user_id,starred);
CREATE TABLE IF NOT EXISTS chat_reports (
  report_id TEXT PRIMARY KEY,
  reporter_id TEXT NOT NULL REFERENCES users(user_id),
  target_user_id TEXT NOT NULL REFERENCES users(user_id),
  chat_id TEXT REFERENCES chats(chat_id) ON DELETE SET NULL,
  reason TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_chat_reports_target ON chat_reports(target_user_id,created_at);
