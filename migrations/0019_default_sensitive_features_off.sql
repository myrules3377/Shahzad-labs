-- Fail closed: create default OFF values only where an Admin has not already configured a value.
INSERT OR IGNORE INTO app_settings(key,value,updated_at) VALUES
 ('feature_enabled_chat_messages','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_groups','false',CURRENT_TIMESTAMP),
 ('feature_enabled_channels','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_read_receipts','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_presence','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_pin','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_mute','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_star','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_disappearing','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_lock','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_reports','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_blocking','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_link_safety','false',CURRENT_TIMESTAMP),
 ('feature_enabled_chat_ai_tools','false',CURRENT_TIMESTAMP),
 ('feature_enabled_videos_send','false',CURRENT_TIMESTAMP),
 ('feature_enabled_audio_voice_send','false',CURRENT_TIMESTAMP),
 ('feature_enabled_files_attachments','false',CURRENT_TIMESTAMP),
 ('feature_enabled_statuses','false',CURRENT_TIMESTAMP),
 ('feature_enabled_app_issue','false',CURRENT_TIMESTAMP),
 ('feature_enabled_wallpapers','false',CURRENT_TIMESTAMP),
 ('feature_enabled_app_builder','false',CURRENT_TIMESTAMP),
 ('feature_enabled_web_research','false',CURRENT_TIMESTAMP),
 ('feature_enabled_ziauddin_academic_research','false',CURRENT_TIMESTAMP),
 ('feature_enabled_self_awareness','false',CURRENT_TIMESTAMP),
 ('tools_master_enabled','false',CURRENT_TIMESTAMP);
WITH RECURSIVE tool_numbers(n) AS (
  SELECT 1 UNION ALL SELECT n+1 FROM tool_numbers WHERE n<104
)
INSERT OR IGNORE INTO app_settings(key,value,updated_at)
SELECT 'tool_enabled_' || n,'false',CURRENT_TIMESTAMP FROM tool_numbers;
INSERT OR IGNORE INTO d1_migrations(name)
VALUES('0019_default_sensitive_features_off.sql');
