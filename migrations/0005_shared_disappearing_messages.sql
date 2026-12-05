-- Make disappearing-message duration a shared chat setting.
-- Existing chats retain the default of disabled; existing messages are untouched.
ALTER TABLE chats ADD COLUMN disappearing_seconds INTEGER NOT NULL DEFAULT 0;
