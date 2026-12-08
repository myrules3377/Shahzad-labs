-- Shahzad premium D1 migration. Existing encrypted envelopes are preserved as legacy version 1.
CREATE TABLE IF NOT EXISTS safety_archive (
  archive_id TEXT PRIMARY KEY,
  entity_type TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  user_id TEXT NOT NULL,
  drive_file_id TEXT,
  payload_json TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  expires_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_safety_archive_expiry ON safety_archive(expires_at);
CREATE INDEX IF NOT EXISTS idx_safety_archive_user ON safety_archive(user_id, created_at);
