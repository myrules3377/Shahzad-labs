import sqlite3
from pathlib import Path

root = Path(__file__).resolve().parents[1]
db = sqlite3.connect(":memory:")
db.execute("PRAGMA foreign_keys = ON")
db.executescript("""
CREATE TABLE users (user_id TEXT PRIMARY KEY);
CREATE TABLE d1_migrations (name TEXT PRIMARY KEY);
CREATE TABLE app_settings (key TEXT PRIMARY KEY,value TEXT NOT NULL,updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP);
CREATE TABLE channels (channel_id TEXT PRIMARY KEY, owner_id TEXT NOT NULL REFERENCES users(user_id));
CREATE TABLE channel_posts (
  post_id TEXT PRIMARY KEY,
  channel_id TEXT NOT NULL REFERENCES channels(channel_id) ON DELETE CASCADE,
  author_id TEXT NOT NULL REFERENCES users(user_id),
  envelope_json TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deleted_at TEXT
);
CREATE TABLE chats (chat_id TEXT PRIMARY KEY);
CREATE TABLE chat_metadata (chat_id TEXT PRIMARY KEY REFERENCES chats(chat_id), chat_type TEXT NOT NULL, display_name TEXT NOT NULL DEFAULT '', icon TEXT NOT NULL DEFAULT '👥');
INSERT INTO users(user_id) VALUES
 ('1234567'),('1234568'),('1234569'),('1234570'),('1234571');
INSERT INTO channels(channel_id,owner_id) VALUES ('channel-a','1234567');
INSERT INTO chats(chat_id) VALUES ('group-a');
""")
for name in (
    "0015_adaptive_quota_foundation.sql",
    "0016_adaptive_quota_policy_controls.sql",
    "0017_phase5_channel_group_governance.sql",
    "0018_api_rate_limits.sql",
    "0019_default_sensitive_features_off.sql",
    "0020_group_photo_storage.sql",
    "0021_admin_chat_replies.sql",
    "0024_channel_media_attachments.sql",
    "0025_google_drive_oauth_state.sql",
):
    sql = (root / "migrations" / name).read_text(encoding="utf-8")
    db.executescript(sql)

tables = {row[0] for row in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}
required = {
    "adaptive_provider_registry", "adaptive_provider_health", "adaptive_provider_usage",
    "adaptive_feature_policies", "adaptive_user_overrides", "adaptive_daily_users",
    "adaptive_user_usage", "adaptive_algorithm_events", "channel_leadership",
    "channel_settings", "group_admins", "group_invite_links", "membership_leave_audit", "security_audit_access",
    "api_rate_limits", "group_photos", "admin_chat_replies", "drive_oauth_states"
}
missing = required - tables
assert not missing, f"Missing migrated tables: {sorted(missing)}"

# Google Drive OAuth state must be single-use, indexed by expiry, and migration-tracked.
db.execute("INSERT INTO drive_oauth_states(state,admin_user,expires_at) VALUES (?,?,?)", ("oauth-state-test", "1234567", "2099-01-01T00:00:00.000Z"))
assert db.execute("SELECT admin_user FROM drive_oauth_states WHERE state='oauth-state-test'").fetchone() == ("1234567",)
db.execute("DELETE FROM drive_oauth_states WHERE state='oauth-state-test'")
assert db.execute("SELECT COUNT(*) FROM drive_oauth_states WHERE state='oauth-state-test'").fetchone()[0] == 0

db.execute("""
INSERT INTO adaptive_provider_registry
(provider_id,display_name,endpoint_url,model_name,protocol,encrypted_api_key,daily_request_capacity,daily_token_capacity,priority,enabled)
VALUES (?,?,?,?,?,?,?,?,?,?)
""", ("test-provider", "Test Provider", "https://api.example.net/v1", "test-model",
      "OPENAI_COMPATIBLE", "ciphertext-only", 100, 10000, 1, 1))
db.execute("""
INSERT INTO adaptive_provider_health(provider_id,status,consecutive_failures)
VALUES ('test-provider','HEALTHY',0)
""")
health = db.execute("SELECT status FROM adaptive_provider_health WHERE provider_id='test-provider'").fetchone()
assert health == ("HEALTHY",)
try:
    db.execute("""
    INSERT INTO adaptive_provider_registry
    (provider_id,display_name,endpoint_url,model_name,protocol)
    VALUES ('bad-provider','Bad','https://bad.example','m','UNSUPPORTED')
    """)
    raise AssertionError("Provider protocol CHECK constraint did not reject invalid protocol")
except sqlite3.IntegrityError:
    pass

db.execute("DELETE FROM adaptive_provider_registry WHERE provider_id='test-provider'")
assert db.execute("SELECT COUNT(*) FROM adaptive_provider_health").fetchone()[0] == 0, "health row must cascade on provider deletion"

db.execute("""
INSERT INTO channel_leadership(channel_id,user_id,leadership_role,appointed_by)
VALUES ('channel-a','1234568','LEADER','1234567'),
       ('channel-a','1234569','LEADER','1234567')
""")
db.execute("""
INSERT INTO channel_leadership(channel_id,user_id,leadership_role,parent_leader_id,appointed_by)
VALUES ('channel-a','1234570','MINI_LEADER','1234568','1234568'),
       ('channel-a','1234571','MINI_LEADER','1234568','1234568')
""")
try:
    db.execute("""
    INSERT INTO channel_leadership(channel_id,user_id,leadership_role,parent_leader_id,appointed_by)
    VALUES ('channel-a','1234567','MINI_LEADER','1234568','1234568')
    """)
    raise AssertionError("Mini Leader max-two trigger did not reject third assignment")
except sqlite3.IntegrityError:
    pass

try:
    db.execute("""
    INSERT INTO channel_leadership(channel_id,user_id,leadership_role,parent_leader_id,appointed_by)
    VALUES ('channel-a','1234567','MINI_LEADER','1234570','1234570')
    """)
    raise AssertionError("Invalid Mini Leader parent was accepted")
except sqlite3.IntegrityError:
    pass

db.execute("INSERT INTO channel_settings(channel_id) VALUES ('channel-a')")
assert db.execute("SELECT member_ids_visibility FROM channel_settings WHERE channel_id='channel-a'").fetchone() == ("HIDDEN",)
assert "description" in {row[1] for row in db.execute("PRAGMA table_info(chat_metadata)") }
db.execute("INSERT INTO group_admins(chat_id,user_id,appointed_by) VALUES ('group-a','1234567','1234567')")
assert db.execute("SELECT COUNT(*) FROM group_admins WHERE chat_id='group-a'").fetchone()[0] == 1

db.execute("""
INSERT INTO group_invite_links(invite_id,chat_id,token_hash,created_by,expires_at)
VALUES ('invite-1','group-a','sha256-hash','1234567',datetime('now','+7 days'))
""")
assert db.execute("SELECT COUNT(*) FROM group_invite_links WHERE chat_id='group-a' AND revoked_at IS NULL").fetchone()[0] == 1
try:
    db.execute("""
    INSERT INTO group_invite_links(invite_id,chat_id,token_hash,created_by,expires_at)
    VALUES ('invite-2','group-a','another-hash','1234567',datetime('now','+7 days'))
    """)
    raise AssertionError("Second active group invite link was accepted")
except sqlite3.IntegrityError:
    pass
db.execute("UPDATE group_invite_links SET revoked_at=CURRENT_TIMESTAMP WHERE invite_id='invite-1'")
db.execute("""
INSERT INTO group_invite_links(invite_id,chat_id,token_hash,created_by,expires_at)
VALUES ('invite-2','group-a','another-hash','1234567',datetime('now','+7 days'))
""")

db.execute("""
INSERT INTO membership_leave_audit(audit_id,scope,resource_id,user_ref,event_type,expires_at)
VALUES ('audit-1','GROUP','group-a','1234568','MEMBER_LEFT',datetime('now','+90 days'))
""")
assert db.execute("SELECT COUNT(*) FROM membership_leave_audit WHERE audit_id='audit-1'").fetchone()[0] == 1

applied = {row[0] for row in db.execute("SELECT name FROM d1_migrations")}
for migration in (
    "0015_adaptive_quota_foundation.sql",
    "0016_adaptive_quota_policy_controls.sql",
    "0017_phase5_channel_group_governance.sql",
    "0018_api_rate_limits.sql",
    "0019_default_sensitive_features_off.sql",
    "0021_admin_chat_replies.sql",
    "0024_channel_media_attachments.sql",
    "0025_google_drive_oauth_state.sql",
):
    assert migration in applied, f"Migration tracking missing {migration}"

db.execute("INSERT INTO group_photos(chat_id,mime_type,image_data,updated_by) VALUES ('group-a','image/png','iVBORw0KGgo=','1234567')")
db.execute("INSERT INTO admin_chat_replies(reply_id,chat_id,admin_id,envelope_json,message_type) VALUES (?,?,?,?,?)", ("reply-1", "group-a", "admin", '{"ciphertext":"encrypted"}', "text"))
assert db.execute("SELECT admin_id FROM admin_chat_replies WHERE reply_id='reply-1'").fetchone() == ("admin",)
assert "expires_at" in {row[1] for row in db.execute("PRAGMA table_info(admin_chat_replies)")}
channel_post_columns = {row[1] for row in db.execute("PRAGMA table_info(channel_posts)")}
assert {"drive_file_id", "mime_type", "original_name"}.issubset(channel_post_columns)
db.execute("INSERT INTO channel_posts(post_id,channel_id,author_id,envelope_json,drive_file_id,mime_type,original_name) VALUES (?,?,?,?,?,?,?)",
           ("media-post", "channel-a", "1234567", "{}", "encrypted-drive-id", "video/mp4", "clip.mp4"))
assert db.execute("SELECT mime_type FROM channel_posts WHERE post_id='media-post'").fetchone() == ("video/mp4",)

assert db.execute("SELECT mime_type FROM group_photos WHERE chat_id='group-a'").fetchone() == ("image/png",)

db.execute("INSERT INTO api_rate_limits(rate_key,window_start,request_count) VALUES ('hashed-test-key',1700000000,1)")
assert db.execute("SELECT request_count FROM api_rate_limits WHERE rate_key='hashed-test-key'").fetchone() == (1,)
assert db.execute("SELECT value FROM app_settings WHERE key='feature_enabled_chat_messages'").fetchone() == ('false',)
assert db.execute("SELECT value FROM app_settings WHERE key='tool_enabled_104'").fetchone() == ('false',)
assert db.execute("SELECT value FROM app_settings WHERE key='tools_master_enabled'").fetchone() == ('false',)

db.executemany(
    "INSERT INTO api_rate_limits(rate_key,window_start,request_count,updated_at) VALUES (?,1,1,datetime('now','-2 days'))",
    [(f"stale-key-{i}",) for i in range(501)]
)
db.execute("DELETE FROM api_rate_limits WHERE updated_at<=datetime('now','-1 day')")
assert db.execute("SELECT COUNT(*) FROM api_rate_limits WHERE rate_key LIKE 'stale-key-%'").fetchone()[0] == 0

db.executemany(
    "INSERT INTO membership_leave_audit(audit_id,scope,resource_id,user_ref,event_type,expires_at) VALUES (?,'GROUP','group-a','1234568','MEMBER_LEFT',datetime('now','-1 day'))",
    [(f"expired-audit-{i}",) for i in range(501)]
)
db.execute("DELETE FROM membership_leave_audit WHERE expires_at<=CURRENT_TIMESTAMP")
assert db.execute("SELECT COUNT(*) FROM membership_leave_audit WHERE audit_id LIKE 'expired-audit-%'").fetchone()[0] == 0
assert db.execute("SELECT COUNT(*) FROM membership_leave_audit WHERE audit_id='audit-1'").fetchone()[0] == 1

print("Disposable SQLite migration checks passed for 0015–0021 and 0024–0025; provider, governance, default-off, rate-limit, Admin reply, channel media, Drive OAuth state and audit-expiry constraints verified.")
