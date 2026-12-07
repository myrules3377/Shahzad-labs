-- Phase 1 adaptive quota, provider registry, chat backup metadata, and security review foundation.
-- Additive only. Does not alter existing login, chat, Drive OAuth, Secret Room, or Admin tables.
-- IMPORTANT: Apply only after 0014_secret_room_scheduling.sql has been safely applied and verified.
-- API credentials are stored only as authenticated ciphertext; plaintext keys must never enter D1.

CREATE TABLE IF NOT EXISTS adaptive_daily_users (
  day_key TEXT NOT NULL,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  display_name_snapshot TEXT NOT NULL DEFAULT '',
  first_seen_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  last_seen_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(day_key, user_id)
);
CREATE INDEX IF NOT EXISTS idx_adaptive_daily_users_day_seen ON adaptive_daily_users(day_key, last_seen_at);

CREATE TABLE IF NOT EXISTS adaptive_user_usage (
  day_key TEXT NOT NULL,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  ai_requests INTEGER NOT NULL DEFAULT 0 CHECK(ai_requests >= 0),
  ai_tokens INTEGER NOT NULL DEFAULT 0 CHECK(ai_tokens >= 0),
  web_requests INTEGER NOT NULL DEFAULT 0 CHECK(web_requests >= 0),
  last_request_at TEXT,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(day_key, user_id)
);
CREATE INDEX IF NOT EXISTS idx_adaptive_user_usage_user_day ON adaptive_user_usage(user_id, day_key DESC);

CREATE TABLE IF NOT EXISTS adaptive_provider_registry (
  provider_id TEXT PRIMARY KEY,
  display_name TEXT NOT NULL,
  endpoint_url TEXT NOT NULL,
  model_name TEXT NOT NULL,
  protocol TEXT NOT NULL CHECK(protocol IN ('GEMINI','GROQ','OPENAI_COMPATIBLE','CUSTOM')),
  encrypted_api_key TEXT,
  encryption_version INTEGER NOT NULL DEFAULT 1,
  daily_request_capacity INTEGER NOT NULL DEFAULT 0 CHECK(daily_request_capacity >= 0),
  daily_token_capacity INTEGER NOT NULL DEFAULT 0 CHECK(daily_token_capacity >= 0),
  priority INTEGER NOT NULL DEFAULT 100,
  enabled INTEGER NOT NULL DEFAULT 0 CHECK(enabled IN (0,1)),
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_adaptive_provider_enabled_priority ON adaptive_provider_registry(enabled, priority, provider_id);

CREATE TABLE IF NOT EXISTS adaptive_provider_usage (
  day_key TEXT NOT NULL,
  provider_id TEXT NOT NULL REFERENCES adaptive_provider_registry(provider_id) ON DELETE CASCADE,
  requests INTEGER NOT NULL DEFAULT 0 CHECK(requests >= 0),
  tokens INTEGER NOT NULL DEFAULT 0 CHECK(tokens >= 0),
  errors INTEGER NOT NULL DEFAULT 0 CHECK(errors >= 0),
  timeouts INTEGER NOT NULL DEFAULT 0 CHECK(timeouts >= 0),
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(day_key, provider_id)
);
CREATE INDEX IF NOT EXISTS idx_adaptive_provider_usage_provider_day ON adaptive_provider_usage(provider_id, day_key DESC);

CREATE TABLE IF NOT EXISTS adaptive_provider_health (
  provider_id TEXT PRIMARY KEY REFERENCES adaptive_provider_registry(provider_id) ON DELETE CASCADE,
  status TEXT NOT NULL DEFAULT 'UNKNOWN' CHECK(status IN ('UNKNOWN','HEALTHY','DEGRADED','UNAVAILABLE','DISABLED')),
  consecutive_failures INTEGER NOT NULL DEFAULT 0 CHECK(consecutive_failures >= 0),
  last_latency_ms INTEGER,
  last_error_code TEXT,
  last_checked_at TEXT,
  cooldown_until TEXT,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS adaptive_quota_snapshots (
  day_key TEXT PRIMARY KEY,
  active_users INTEGER NOT NULL DEFAULT 0 CHECK(active_users >= 0),
  configured_request_capacity INTEGER NOT NULL DEFAULT 0 CHECK(configured_request_capacity >= 0),
  configured_token_capacity INTEGER NOT NULL DEFAULT 0 CHECK(configured_token_capacity >= 0),
  equal_user_limit INTEGER NOT NULL DEFAULT 0 CHECK(equal_user_limit >= 0),
  calculated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS adaptive_answer_cache_metadata (
  cache_key_hash TEXT PRIMARY KEY,
  cache_namespace TEXT NOT NULL,
  source_count INTEGER NOT NULL DEFAULT 0 CHECK(source_count >= 0),
  payload_bytes INTEGER NOT NULL DEFAULT 0 CHECK(payload_bytes >= 0),
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  expires_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_adaptive_cache_expiry ON adaptive_answer_cache_metadata(expires_at);

CREATE TABLE IF NOT EXISTS adaptive_algorithm_events (
  event_id TEXT PRIMARY KEY,
  day_key TEXT NOT NULL,
  user_id TEXT REFERENCES users(user_id) ON DELETE SET NULL,
  mode TEXT NOT NULL,
  decision TEXT NOT NULL,
  reason_code TEXT NOT NULL,
  provider_id TEXT,
  latency_ms INTEGER,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_adaptive_events_user_time ON adaptive_algorithm_events(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_adaptive_events_day_mode ON adaptive_algorithm_events(day_key, mode, created_at DESC);

CREATE TABLE IF NOT EXISTS adaptive_request_metrics (
  day_key TEXT NOT NULL,
  metric_name TEXT NOT NULL,
  metric_value INTEGER NOT NULL DEFAULT 0,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(day_key, metric_name)
);

CREATE TABLE IF NOT EXISTS chat_sync_jobs (
  job_id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  batch_id TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','RUNNING','SYNCED','RETRY','FAILED','CANCELLED')),
  message_count INTEGER NOT NULL DEFAULT 0 CHECK(message_count >= 0),
  attempt_count INTEGER NOT NULL DEFAULT 0 CHECK(attempt_count >= 0),
  next_attempt_at TEXT,
  last_error_code TEXT,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE(user_id, batch_id)
);
CREATE INDEX IF NOT EXISTS idx_chat_sync_jobs_ready ON chat_sync_jobs(status, next_attempt_at, created_at);
CREATE INDEX IF NOT EXISTS idx_chat_sync_jobs_user ON chat_sync_jobs(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS chat_backup_metadata (
  backup_id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  drive_file_id TEXT NOT NULL,
  batch_id TEXT NOT NULL,
  message_count INTEGER NOT NULL DEFAULT 0 CHECK(message_count >= 0),
  ciphertext_sha256 TEXT NOT NULL,
  encryption_version INTEGER NOT NULL DEFAULT 1,
  backup_status TEXT NOT NULL DEFAULT 'SYNCED' CHECK(backup_status IN ('SYNCED','DELETE_PENDING','DELETED','ERROR')),
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  verified_at TEXT,
  UNIQUE(user_id, batch_id)
);
CREATE INDEX IF NOT EXISTS idx_chat_backup_user_time ON chat_backup_metadata(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS user_security_settings (
  user_id TEXT PRIMARY KEY REFERENCES users(user_id) ON DELETE CASCADE,
  review_enabled INTEGER NOT NULL DEFAULT 0 CHECK(review_enabled IN (0,1)),
  updated_by TEXT NOT NULL DEFAULT 'system',
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS security_events (
  event_id TEXT PRIMARY KEY,
  user_id TEXT REFERENCES users(user_id) ON DELETE SET NULL,
  policy_code TEXT NOT NULL,
  risk_level TEXT NOT NULL CHECK(risk_level IN ('LOW','MEDIUM','HIGH','CRITICAL')),
  action_taken TEXT NOT NULL CHECK(action_taken IN ('REFUSED','ALLOWED','FLAGGED','RATE_LIMITED')),
  review_status TEXT NOT NULL DEFAULT 'PENDING' CHECK(review_status IN ('PENDING','REVIEWED','DISMISSED','ESCALATED')),
  message_fingerprint TEXT,
  safe_context_json TEXT,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  reviewed_by TEXT,
  reviewed_at TEXT
);
CREATE INDEX IF NOT EXISTS idx_security_events_user_time ON security_events(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_security_events_review ON security_events(review_status, risk_level, created_at DESC);

INSERT OR IGNORE INTO d1_migrations(name) VALUES('0015_adaptive_quota_foundation.sql');
