-- 2026-07-29 组织维字段默认值由 '' 调整为 '0'（已执行旧版 org-attrs 的环境）
-- 设计：docs/sdd/digital/statistics/2026-07-28-org-usage-quota-design.md
-- 表：chat_message_token, chat_message_history
-- 前置：已执行 2026-07-29-chat-message-org-attrs.sql（旧 DEFAULT ''）
-- 说明：新环境直接用已改默认值的 org-attrs.sql，无需执行本脚本

-- [2026-07-29] Token：默认值改为 0，存量空串改为 0
ALTER TABLE `chat_message_token`
  MODIFY COLUMN `enterprise_id` varchar(64) NOT NULL DEFAULT '0' COMMENT '企业ID（Org）；0=未设置',
  MODIFY COLUMN `group_id` varchar(64) NOT NULL DEFAULT '0' COMMENT '业务集团ID（WebhookVo.groupId；非会话文件夹）；0=未设置';

UPDATE `chat_message_token`
SET `enterprise_id` = '0'
WHERE `enterprise_id` = '';

UPDATE `chat_message_token`
SET `group_id` = '0'
WHERE `group_id` = '';

-- [2026-07-29] History：默认值改为 0，存量空串改为 0
ALTER TABLE `chat_message_history`
  MODIFY COLUMN `enterprise_id` varchar(64) NOT NULL DEFAULT '0' COMMENT '企业ID（Org）；0=未设置',
  MODIFY COLUMN `group_id` varchar(64) NOT NULL DEFAULT '0' COMMENT '业务集团ID（WebhookVo.groupId；非会话文件夹）；0=未设置';

UPDATE `chat_message_history`
SET `enterprise_id` = '0'
WHERE `enterprise_id` = '';

UPDATE `chat_message_history`
SET `group_id` = '0'
WHERE `group_id` = '';
