-- Optimize the membership lookup used by chat list and access checks.
-- The existing PRIMARY KEY(chat_id, user_id) remains unchanged.
CREATE INDEX IF NOT EXISTS idx_chat_members_user_chat
ON chat_members(user_id, chat_id);
