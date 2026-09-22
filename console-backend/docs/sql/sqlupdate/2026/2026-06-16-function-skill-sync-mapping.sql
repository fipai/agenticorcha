-- [2026-06-16] 技能同步第三方映射表
-- 设计：docs/sdd/digital/function/技能同步到第三方方案（李辉老师侧）.md

CREATE TABLE `function_skill_sync_mapping` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `function_id` BIGINT NOT NULL DEFAULT 0 COMMENT 'function_detail.id',
  `function_code` VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'function_detail.code，对应 source_skill_id',
  `source_system` VARCHAR(64) NOT NULL DEFAULT 'agenticorcha-console-service' COMMENT '来源系统标识',
  `local_skill_id` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '接收方 custom_skills 主键',
  `last_action` VARCHAR(32) NOT NULL DEFAULT '' COMMENT 'created/updated/skipped/failed/archived',
  `last_source_updated_at` DATETIME(3) NOT NULL DEFAULT '1970-01-01 00:00:00.000' COMMENT '上次推送使用的 source_updated_at',
  `last_synced_at` DATETIME(3) NOT NULL DEFAULT '1970-01-01 00:00:00.000' COMMENT '上次同步完成时间',
  `last_error_message` VARCHAR(512) NOT NULL DEFAULT '' COMMENT '最近一次失败原因（成功清空）',
  `last_permission_center_function_id` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '上次推送的权限中心功能 id（function_external_binding binding_type=2 external_id）',
  `create_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_source_code` (`source_system`, `function_code`),
  KEY `idx_function_id` (`function_id`),
  KEY `idx_last_synced_at` (`last_synced_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能同步第三方映射与游标';
