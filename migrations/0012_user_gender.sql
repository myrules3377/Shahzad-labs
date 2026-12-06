-- Add gender for existing users without changing existing accounts.
ALTER TABLE users ADD COLUMN gender TEXT NOT NULL DEFAULT 'Prefer not to say'
  CHECK (gender IN ('Male','Female','Other / Non-binary','Prefer not to say'));
INSERT OR IGNORE INTO d1_migrations(name) VALUES('0012_user_gender.sql');
