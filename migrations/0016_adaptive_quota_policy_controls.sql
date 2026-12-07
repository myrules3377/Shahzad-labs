-- Phase 2 policy controls. Additive only; apply after 0015_adaptive_quota_foundation.sql.
-- Hard ceilings: MAIN_AI=30, CHAT_SUMMARIZE=16, OTHER_TOOLS=20.
-- Special override bypasses the equal-share allocation only; it never bypasses hard ceilings or provider capacity.

CREATE TABLE IF NOT EXISTS adaptive_feature_policies (
  feature_class TEXT PRIMARY KEY CHECK(feature_class IN ('MAIN_AI','CHAT_SUMMARIZE','OTHER_TOOLS')),
  hard_cap INTEGER NOT NULL CHECK(hard_cap >= 0),
  enabled INTEGER NOT NULL DEFAULT 1 CHECK(enabled IN (0,1)),
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT OR IGNORE INTO adaptive_feature_policies(feature_class,hard_cap,enabled) VALUES
  ('MAIN_AI',30,1),
  ('CHAT_SUMMARIZE',16,1),
  ('OTHER_TOOLS',20,1);

CREATE TABLE IF NOT EXISTS adaptive_user_overrides (
  user_id TEXT PRIMARY KEY REFERENCES users(user_id) ON DELETE CASCADE,
  quota_cap_enabled INTEGER NOT NULL DEFAULT 1 CHECK(quota_cap_enabled IN (0,1)),
  main_ai_limit INTEGER NOT NULL DEFAULT 30 CHECK(main_ai_limit BETWEEN 0 AND 30),
  summarize_limit INTEGER NOT NULL DEFAULT 16 CHECK(summarize_limit BETWEEN 0 AND 16),
  other_tools_limit INTEGER NOT NULL DEFAULT 20 CHECK(other_tools_limit BETWEEN 0 AND 20),
  reason TEXT NOT NULL DEFAULT '',
  updated_by TEXT NOT NULL,
  updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT OR IGNORE INTO d1_migrations(name) VALUES('0016_adaptive_quota_policy_controls.sql');
