-- Server-side contact book used to enforce private status audiences.
CREATE TABLE IF NOT EXISTS user_contacts (
  owner_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  contact_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  display_name TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(owner_id,contact_id),
  CHECK(owner_id <> contact_id)
);
CREATE INDEX IF NOT EXISTS idx_user_contacts_owner ON user_contacts(owner_id,display_name);
