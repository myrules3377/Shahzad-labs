import sqlite3
from pathlib import Path

root = Path(__file__).resolve().parents[1]
db = sqlite3.connect(":memory:")
db.execute("PRAGMA foreign_keys = ON")
db.executescript("""
CREATE TABLE users (user_id TEXT PRIMARY KEY);
CREATE TABLE d1_migrations (name TEXT PRIMARY KEY);
INSERT INTO users(user_id) VALUES ('1234567');
""")
for name in ("0015_adaptive_quota_foundation.sql", "0016_adaptive_quota_policy_controls.sql"):
    sql = (root / "migrations" / name).read_text(encoding="utf-8")
    db.executescript(sql)

tables = {row[0] for row in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}
required = {
    "adaptive_provider_registry", "adaptive_provider_health", "adaptive_provider_usage",
    "adaptive_feature_policies", "adaptive_user_overrides", "adaptive_daily_users",
    "adaptive_user_usage", "adaptive_algorithm_events"
}
missing = required - tables
assert not missing, f"Missing migrated tables: {sorted(missing)}"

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
applied = {row[0] for row in db.execute("SELECT name FROM d1_migrations")}
assert "0015_adaptive_quota_foundation.sql" in applied
assert "0016_adaptive_quota_policy_controls.sql" in applied
print("Disposable SQLite migration checks passed for 0015 and 0016; provider constraints and cascade verified.")
