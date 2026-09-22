-- [2026-06-10] bot_channel 下游 HTTP 请求鉴权头（可选）
ALTER TABLE `bot_channel`
  ADD COLUMN `auth_key` VARCHAR(100) NOT NULL DEFAULT '' COMMENT 'HTTP 请求头名称，如 Authorization' AFTER `app_key`,
  ADD COLUMN `auth_value` VARCHAR(512) NOT NULL DEFAULT '' COMMENT 'HTTP 请求头取值，如 Bearer xxx' AFTER `auth_key`;
