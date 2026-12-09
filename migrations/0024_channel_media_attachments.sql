-- Add encrypted media support for channel posts. Existing text posts remain unchanged.
ALTER TABLE channel_posts ADD COLUMN drive_file_id TEXT;
ALTER TABLE channel_posts ADD COLUMN mime_type TEXT;
ALTER TABLE channel_posts ADD COLUMN original_name TEXT;
CREATE INDEX IF NOT EXISTS idx_channel_posts_media ON channel_posts(channel_id,drive_file_id);
INSERT OR IGNORE INTO d1_migrations(name) VALUES('0024_channel_media_attachments.sql');
