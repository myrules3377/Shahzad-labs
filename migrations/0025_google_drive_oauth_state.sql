-- Persist one-time, short-lived Google OAuth state for the Admin Drive connection flow.
-- State is single-use and expires after 30 minutes in the Worker callback.
CREATE TABLE IF NOT EXISTS drive_oauth_states (
  state TEXT PRIMARY KEY,
  admin_user TEXT NOT NULL,
  expires_at TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_drive_oauth_states_expiry
  ON drive_oauth_states(expires_at);
INSERT OR IGNORE INTO d1_migrations(name) VALUES('0025_google_drive_oauth_state.sql');
