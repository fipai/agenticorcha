-- 数字人外部资源绑定（如 UniSphere）；human_external_binding 与 function_external_binding 同构
-- 2026/05/09
CREATE TABLE `human_external_binding` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `human_id` BIGINT NOT NULL COMMENT '数字人id，关联 digital_human.id',
  `binding_type` TINYINT NOT NULL COMMENT '2=新权限中心功能id(UniSphere) 等',
  `external_id` VARCHAR(128) NOT NULL COMMENT '外部资源主键（字符串）',
  `sort` INT DEFAULT '0' COMMENT '同一数字人同类型下排序',
  `remark` VARCHAR(255) DEFAULT '' COMMENT '备注/扩展说明',
  `status` TINYINT NOT NULL DEFAULT '1' COMMENT '状态：1 正常 0 已删除（逻辑删）',
  `create_by` BIGINT UNSIGNED NOT NULL COMMENT '创建人id',
  `create_time` TIMESTAMP NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` BIGINT UNSIGNED NOT NULL COMMENT '更新人id',
  `update_time` TIMESTAMP NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_human_binding_type` (`human_id`,`binding_type`),
  UNIQUE KEY `idx_human_ext_identity` (`human_id`,`binding_type`,`external_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人外部资源绑定';

-- ---------------------------------------------------------------------------
-- digital_human.introduce_url  2026/05/11
-- ---------------------------------------------------------------------------
ALTER TABLE `digital_human`
  ADD COLUMN `introduce_url` VARCHAR(512) NOT NULL DEFAULT '' COMMENT '介绍页地址（可选，空串表示未配置）' AFTER `cover_url`;
