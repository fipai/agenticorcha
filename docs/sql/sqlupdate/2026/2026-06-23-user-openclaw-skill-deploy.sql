-- [2026-06-23] OpenClaw 用户技能下发记录
-- 设计：docs/sdd/llm/openclaw/2026-06-23-openclaw-skill-deploy-design.md

CREATE TABLE `user_openclaw_skill_deploy` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `system_id` INT NOT NULL DEFAULT 164 COMMENT '系统 id，与 user_openclaw_binding 一致',
  `user_id` BIGINT NOT NULL DEFAULT 0 COMMENT '用户 boId',
  `function_id` BIGINT NOT NULL DEFAULT 0 COMMENT 'function_detail.id',
  `function_code` VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'function_detail.code',
  `skill_name` VARCHAR(100) NOT NULL DEFAULT '' COMMENT 'english_name，对应 batch name',
  `content_sha256` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '上次成功 add/update 的 process_desc SHA-256',
  `last_delivery_id` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '对方返回 deliveryId',
  `deploy_status` VARCHAR(32) NOT NULL DEFAULT '' COMMENT 'ready/deleted/failed',
  `last_action` VARCHAR(32) NOT NULL DEFAULT '' COMMENT 'add/update/delete/skip',
  `last_source_updated_at` DATETIME(3) NOT NULL DEFAULT '1970-01-01 00:00:00.000' COMMENT '来源侧更新时间快照',
  `last_synced_at` DATETIME(3) NOT NULL DEFAULT '1970-01-01 00:00:00.000' COMMENT '上次 batch 完成时间',
  `last_error_message` VARCHAR(512) NOT NULL DEFAULT '' COMMENT '失败原因，成功清空',
  `create_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_function` (`user_id`, `function_id`),
  KEY `idx_user_status` (`user_id`, `deploy_status`),
  KEY `idx_function_id` (`function_id`),
  KEY `idx_last_synced_at` (`last_synced_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='OpenClaw 用户标准技能下发记录';
