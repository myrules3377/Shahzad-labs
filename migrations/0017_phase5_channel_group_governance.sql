-- Phase 5 additive leadership, group-admin, visibility, and minimized leave-audit foundation.
-- Existing channel_members.role CHECK remains untouched for compatibility.

CREATE TABLE IF NOT EXISTS channel_leadership (
  channel_id TEXT NOT NULL REFERENCES channels(channel_id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  leadership_role TEXT NOT NULL CHECK (leadership_role IN ('LEADER','MINI_LEADER')),
  parent_leader_id TEXT,
  active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0,1)),
  appointed_by TEXT NOT NULL REFERENCES users(user_id),
  appointed_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (channel_id,user_id),
  FOREIGN KEY (channel_id,parent_leader_id)
    REFERENCES channel_leadership(channel_id,user_id) ON DELETE CASCADE,
  CHECK (
    (leadership_role='LEADER' AND parent_leader_id IS NULL) OR
    (leadership_role='MINI_LEADER' AND parent_leader_id IS NOT NULL)
  )
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_channel_leadership_active_role
ON channel_leadership(channel_id,user_id,leadership_role) WHERE active=1;
CREATE INDEX IF NOT EXISTS idx_channel_leadership_parent
ON channel_leadership(channel_id,parent_leader_id,active);

CREATE TRIGGER IF NOT EXISTS trg_channel_mini_leader_max_insert
BEFORE INSERT ON channel_leadership
WHEN NEW.active=1 AND NEW.leadership_role='MINI_LEADER'
BEGIN
  SELECT CASE WHEN (
    SELECT COUNT(*) FROM channel_leadership
    WHERE channel_id=NEW.channel_id AND parent_leader_id=NEW.parent_leader_id
      AND leadership_role='MINI_LEADER' AND active=1
  ) >= 2 THEN RAISE(ABORT,'A Leader may have at most two Mini Leaders') END;
  SELECT CASE WHEN NOT EXISTS (
    SELECT 1 FROM channel_leadership
    WHERE channel_id=NEW.channel_id AND user_id=NEW.parent_leader_id
      AND leadership_role='LEADER' AND active=1
  ) THEN RAISE(ABORT,'Mini Leader parent must be an active Leader in this channel') END;
END;

CREATE TRIGGER IF NOT EXISTS trg_channel_mini_leader_max_update
BEFORE UPDATE OF active,leadership_role,parent_leader_id ON channel_leadership
WHEN NEW.active=1 AND NEW.leadership_role='MINI_LEADER'
BEGIN
  SELECT CASE WHEN (
    SELECT COUNT(*) FROM channel_leadership
    WHERE channel_id=NEW.channel_id AND parent_leader_id=NEW.parent_leader_id
      AND leadership_role='MINI_LEADER' AND active=1 AND user_id<>NEW.user_id
  ) >= 2 THEN RAISE(ABORT,'A Leader may have at most two Mini Leaders') END;
  SELECT CASE WHEN NOT EXISTS (
    SELECT 1 FROM channel_leadership
    WHERE channel_id=NEW.channel_id AND user_id=NEW.parent_leader_id
      AND leadership_role='LEADER' AND active=1
  ) THEN RAISE(ABORT,'Mini Leader parent must be an active Leader in this channel') END;
END;

CREATE TABLE IF NOT EXISTS channel_settings (
  channel_id TEXT PRIMARY KEY REFERENCES channels(channel_id) ON DELETE CASCADE,
  member_ids_visibility TEXT NOT NULL DEFAULT 'HIDDEN'
    CHECK(member_ids_visibility IN ('HIDDEN','SHOW')),
  updated_by TEXT REFERENCES users(user_id),
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE chat_metadata ADD COLUMN description TEXT NOT NULL DEFAULT '';

CREATE TABLE IF NOT EXISTS group_admins (
  chat_id TEXT NOT NULL REFERENCES chats(chat_id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  appointed_by TEXT NOT NULL REFERENCES users(user_id),
  appointed_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(chat_id,user_id)
);
CREATE INDEX IF NOT EXISTS idx_group_admins_user ON group_admins(user_id,chat_id);


CREATE TABLE IF NOT EXISTS group_invite_links (
  invite_id TEXT PRIMARY KEY,
  chat_id TEXT NOT NULL REFERENCES chats(chat_id) ON DELETE CASCADE,
  token_hash TEXT NOT NULL UNIQUE,
  created_by TEXT NOT NULL REFERENCES users(user_id),
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  expires_at TEXT NOT NULL,
  revoked_at TEXT
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_group_invite_one_active
ON group_invite_links(chat_id) WHERE revoked_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_group_invite_expiry
ON group_invite_links(expires_at,revoked_at);

CREATE TABLE IF NOT EXISTS membership_leave_audit (
  audit_id TEXT PRIMARY KEY,
  scope TEXT NOT NULL CHECK(scope IN ('CHANNEL','GROUP')),
  resource_id TEXT NOT NULL,
  user_ref TEXT NOT NULL,
  event_type TEXT NOT NULL CHECK(event_type IN ('MEMBER_LEFT','MEMBER_REMOVED')),
  occurred_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  expires_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_membership_leave_audit_expiry
ON membership_leave_audit(expires_at);

CREATE TABLE IF NOT EXISTS security_audit_access (
  access_id TEXT PRIMARY KEY,
  actor_id TEXT NOT NULL,
  purpose TEXT NOT NULL,
  resource_scope TEXT NOT NULL CHECK(resource_scope IN ('CHANNEL','GROUP')),
  resource_id TEXT NOT NULL,
  request_id TEXT NOT NULL,
  accessed_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_security_audit_access_time
ON security_audit_access(accessed_at DESC);

INSERT OR IGNORE INTO d1_migrations(name)
VALUES('0017_phase5_channel_group_governance.sql');
