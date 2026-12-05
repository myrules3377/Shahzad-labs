-- Additive delivery acknowledgement timestamp. Existing read receipts remain intact.
ALTER TABLE message_user_states ADD COLUMN delivered_at TEXT;
CREATE INDEX IF NOT EXISTS idx_message_delivery_user ON message_user_states(user_id,delivered_at);
