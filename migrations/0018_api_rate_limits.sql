-- Phase 6/7: global API rate-limit state. Keys are SHA-256 digests; raw IPs are never stored.
CREATE TABLE IF NOT EXISTS api_rate_limits (
  rate_key TEXT PRIMARY KEY,
  window_start INTEGER NOT NULL,
  request_count INTEGER NOT NULL CHECK(request_count >= 0),
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_api_rate_limits_updated
ON api_rate_limits(updated_at);
INSERT OR IGNORE INTO d1_migrations(name)
VALUES('0018_api_rate_limits.sql');
