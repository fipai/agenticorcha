-- 2026-07-29 chat_message_token / chat_message_history 增加企业与业务集团字段
-- 设计：docs/sdd/digital/statistics/2026-07-28-org-usage-quota-design.md
-- 表：chat_message_token, chat_message_history
-- 说明：group_id = 业务集团（WebhookVo.groupId / chat_stage.group_id）
--       与 chat_message_conversation.group_id（会话文件夹）同名不同义，勿 JOIN 混淆
--       enterprise_id / group_id 默认 '0' 表示未设置

-- [2026-07-29] Token 明细组织维
ALTER TABLE `chat_message_token`
  ADD COLUMN `enterprise_id` varchar(64) NOT NULL DEFAULT '0' COMMENT '企业ID（Org）；0=未设置' AFTER `system_id`,
  ADD COLUMN `group_id` varchar(64) NOT NULL DEFAULT '0' COMMENT '业务集团ID（WebhookVo.groupId；非会话文件夹）；0=未设置' AFTER `enterprise_id`,
  ADD KEY `idx_token_enterprise_ctime` (`enterprise_id`, `create_time`),
  ADD KEY `idx_token_group_ctime` (`group_id`, `create_time`);

-- [2026-07-29] History 组织维（请求次数按企业/集团统计）
ALTER TABLE `chat_message_history`
  ADD COLUMN `enterprise_id` varchar(64) NOT NULL DEFAULT '0' COMMENT '企业ID（Org）；0=未设置' AFTER `system_id`,
  ADD COLUMN `group_id` varchar(64) NOT NULL DEFAULT '0' COMMENT '业务集团ID（WebhookVo.groupId；非会话文件夹）；0=未设置' AFTER `enterprise_id`,
  ADD KEY `idx_history_enterprise_ctime` (`enterprise_id`, `create_time`),
  ADD KEY `idx_history_group_ctime` (`group_id`, `create_time`);
