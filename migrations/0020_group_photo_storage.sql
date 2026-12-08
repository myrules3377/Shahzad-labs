-- Small, validated group profile photos stored as base64 data in D1.
CREATE TABLE IF NOT EXISTS group_photos (
  chat_id TEXT PRIMARY KEY REFERENCES chats(chat_id) ON DELETE CASCADE,
  mime_type TEXT NOT NULL CHECK(mime_type IN ('image/jpeg','image/png','image/webp')),
  image_data TEXT NOT NULL,
  updated_by TEXT NOT NULL REFERENCES users(user_id),
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
INSERT OR IGNORE INTO d1_migrations(name)
VALUES('0020_group_photo_storage.sql');
