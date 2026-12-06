-- Additive roadmap foundation. Existing tables and records are preserved.
CREATE TABLE IF NOT EXISTS vip_rooms (
  room_id TEXT PRIMARY KEY,
  chat_id TEXT NOT NULL UNIQUE REFERENCES chats(chat_id) ON DELETE CASCADE,
  created_by TEXT NOT NULL REFERENCES users(user_id),
  code_hash TEXT NOT NULL,
  expires_at TEXT NOT NULL,
  max_members INTEGER NOT NULL DEFAULT 20 CHECK(max_members BETWEEN 2 AND 20),
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_vip_rooms_expiry ON vip_rooms(expires_at);
CREATE TABLE IF NOT EXISTS vip_room_members (
  room_id TEXT NOT NULL REFERENCES vip_rooms(room_id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  joined_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(room_id,user_id)
);
CREATE TABLE IF NOT EXISTS vip_room_attempts (
  attempt_id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  attempted_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  succeeded INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_vip_room_attempts_user_time ON vip_room_attempts(user_id,attempted_at);
CREATE TABLE IF NOT EXISTS user_restrictions (
  restriction_id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  restriction_type TEXT NOT NULL CHECK(restriction_type IN ('WARNING','AUTO_BLOCK','BAN')),
  reason TEXT NOT NULL,
  expires_at TEXT,
  active INTEGER NOT NULL DEFAULT 1,
  created_by TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_user_restrictions_active ON user_restrictions(user_id,active,expires_at);
CREATE TABLE IF NOT EXISTS link_guard_events (
  event_id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  risk_level TEXT NOT NULL CHECK(risk_level IN ('SUSPICIOUS','HIGH')),
  signal_count INTEGER NOT NULL DEFAULT 1,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_link_guard_events_user_time ON link_guard_events(user_id,created_at);
CREATE TABLE IF NOT EXISTS push_devices (
  device_id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  provider TEXT NOT NULL DEFAULT 'FCM',
  token TEXT NOT NULL,
  platform TEXT NOT NULL DEFAULT 'ANDROID',
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE(user_id,token)
);
CREATE INDEX IF NOT EXISTS idx_push_devices_user ON push_devices(user_id);
CREATE TABLE IF NOT EXISTS admin_moderation_log (
  log_id TEXT PRIMARY KEY,
  admin_id TEXT NOT NULL,
  target_user_id TEXT NOT NULL,
  action TEXT NOT NULL,
  reason TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
INSERT OR IGNORE INTO d1_migrations(name) VALUES('0013_combined_roadmap_foundation.sql');
