-- Canonical mapping for each two-member DIRECT conversation.
-- Existing chats and encrypted messages are preserved; duplicate legacy threads remain readable.
CREATE TABLE IF NOT EXISTS direct_chat_pairs (
  pair_key TEXT PRIMARY KEY,
  chat_id TEXT NOT NULL UNIQUE
);

INSERT OR IGNORE INTO direct_chat_pairs(pair_key, chat_id)
SELECT pair_key, chat_id
FROM (
  SELECT
    CASE WHEN a.user_id < b.user_id
      THEN a.user_id || ':' || b.user_id
      ELSE b.user_id || ':' || a.user_id
    END AS pair_key,
    c.chat_id AS chat_id,
    ROW_NUMBER() OVER (
      PARTITION BY CASE WHEN a.user_id < b.user_id
        THEN a.user_id || ':' || b.user_id
        ELSE b.user_id || ':' || a.user_id
      END
      ORDER BY
        (SELECT COUNT(*) FROM messages m WHERE m.chat_id = c.chat_id AND m.deleted_at IS NULL) DESC,
        c.created_at ASC,
        c.chat_id ASC
    ) AS pair_rank
  FROM chats c
  JOIN chat_members a ON a.chat_id = c.chat_id
  JOIN chat_members b ON b.chat_id = c.chat_id AND a.user_id < b.user_id
  LEFT JOIN chat_metadata meta ON meta.chat_id = c.chat_id
  WHERE (SELECT COUNT(*) FROM chat_members members WHERE members.chat_id = c.chat_id) = 2
    AND COALESCE(meta.chat_type, 'DIRECT') = 'DIRECT'
) ranked
WHERE pair_rank = 1;

INSERT OR IGNORE INTO d1_migrations(name) VALUES('0009_direct_chat_pairs.sql');
