-- 工具(skill_detail)外部资源绑定；表结构与 function_external_binding 同构
-- 2026/06/23
CREATE TABLE `tool_external_binding` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tool_id` BIGINT NOT NULL COMMENT '工具id，关联 skill_detail.id',
  `binding_type` TINYINT NOT NULL COMMENT '绑定类型，2:新权限中心功能id',
  `external_id` VARCHAR(128) NOT NULL COMMENT '外部资源主键（字符串）',
  `sort` INT DEFAULT 0 COMMENT '同一工具同类型下排序',
  `remark` VARCHAR(255) DEFAULT '' COMMENT '备注/扩展说明',
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1 正常 0 已删除（逻辑删）',
  `create_by` BIGINT UNSIGNED NOT NULL COMMENT '创建人id',
  `create_time` TIMESTAMP NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` BIGINT UNSIGNED NOT NULL COMMENT '更新人id',
  `update_time` TIMESTAMP NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `idx_tool_ext_identity` (`tool_id`,`binding_type`,`external_id`),
  UNIQUE KEY `idx_binding_type_external` (`binding_type`,`external_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='工具外部资源绑定';
