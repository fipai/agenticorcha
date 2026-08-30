-- [2026-07-22] 知识库多企业归属（权威中间表，不在 knowledge_base 上加企业列）
-- 设计：docs/sdd/knowledge/design/2026-07-22-enterprise-knowledge-isolation-design.md
CREATE TABLE IF NOT EXISTS `knowledge_base_enterprise` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `knowledge_id` bigint NOT NULL COMMENT 'knowledge_base.knowledge_id',
  `enterprise_id` bigint NOT NULL DEFAULT 0 COMMENT '企业ID，0=平台共享',
  `status` tinyint NOT NULL DEFAULT 1 COMMENT '1正常 0删除',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kb_enterprise` (`knowledge_id`, `enterprise_id`),
  KEY `idx_enterprise_status` (`enterprise_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库-企业多对多归属';

-- 存量知识库默认挂平台 0（运营再按需追加企业）
INSERT IGNORE INTO `knowledge_base_enterprise` (`knowledge_id`, `enterprise_id`, `status`)
SELECT `knowledge_id`, 0, 1 FROM `knowledge_base` WHERE `status` = 1;