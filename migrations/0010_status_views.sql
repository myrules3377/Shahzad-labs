-- Track which authorized contacts have opened each status.
CREATE TABLE IF NOT EXISTS status_views (
  status_id TEXT NOT NULL REFERENCES statuses(status_id) ON DELETE CASCADE,
  viewer_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  viewed_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(status_id, viewer_id)
);
CREATE INDEX IF NOT EXISTS idx_status_views_viewer ON status_views(viewer_id, viewed_at);
INSERT OR IGNORE INTO d1_migrations(name) VALUES('0010_status_views.sql');
