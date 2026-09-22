-- 2026-07-31 MCP name/alias 语义对齐 WeKnora
-- 前置：2026-07-31-mcp-server-config-and-human-binding.sql
-- 变更：
--   name = 英文稳定标识（企业内唯一，创建后不可改）
--   alias = 展示别名（不限字符集，可改，取消唯一约束）
-- 依赖设计：docs/sdd/mcp/design/2026-07-31-mcp-server-enterprise-binding-design.md

-- [2026-07-31] 取消别名唯一约束；别名列扩至 255
-- 说明：若库从未建过 uk_mcp_enterprise_alias（例如直接用已订正后的建表脚本），跳过 DROP
SET @idx_exists := (
  SELECT COUNT(1)
  FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'mcp_server_config'
    AND index_name = 'uk_mcp_enterprise_alias'
);
SET @sql := IF(
  @idx_exists > 0,
  'ALTER TABLE `mcp_server_config` DROP INDEX `uk_mcp_enterprise_alias`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

ALTER TABLE `mcp_server_config`
  MODIFY COLUMN `name` varchar(255) NOT NULL DEFAULT '' COMMENT '英文稳定标识（工具名前缀），企业内唯一，创建后不可改',
  MODIFY COLUMN `alias` varchar(255) NOT NULL DEFAULT '' COMMENT '展示别名，不限字符集，可改';

-- [2026-07-31] 订正平台样例：若仍为「中文 name + 英文 alias」则对调
UPDATE `mcp_server_config`
SET
  `name` = 'web_search',
  `alias` = '联网搜索',
  `description` = IF(`description` = '' OR `description` IS NULL,
    '平台样例 MCP：联网搜索（ClawAgent mcp_web_search），Agent 可 tools/call 取实时检索结果',
    `description`)
WHERE `enterprise_id` = 0
  AND `status` = 1
  AND (
    (`alias` = 'web_search' AND `name` <> 'web_search')
    OR (`name` = '联网搜索' AND `alias` = 'web_search')
  );
