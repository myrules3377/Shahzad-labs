-- Secret Room scheduling. Existing VIP room records start immediately.
ALTER TABLE vip_rooms ADD COLUMN starts_at TEXT NOT NULL DEFAULT '1970-01-01T00:00:00.000Z';
CREATE INDEX IF NOT EXISTS idx_vip_rooms_start_expiry ON vip_rooms(starts_at,expires_at);
INSERT OR IGNORE INTO d1_migrations(name) VALUES('0014_secret_room_scheduling.sql');
