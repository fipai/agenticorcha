-- 2026-07-31 MCP 可用样例：平台级 web_search（来源 ClawAgent system-servers）
-- 设计：docs/sdd/mcp/design/2026-07-31-mcp-server-enterprise-binding-design.md
-- 依赖：先执行 2026-07-31-mcp-server-config-and-human-binding.sql
-- 来源：ClawAgent application-local.yml / V33__system_mcp_web_search.sql
--   url=http://10.212.70.23:8080/mcp-servers/search
--   auth=Bearer（对应 clawagent.mcp.web_search.token）
-- 说明：token 取自本地样例配置，生产请改成正式密钥后再绑定数字人

-- [2026-07-31] 平台样例 MCP：web_search
INSERT INTO `mcp_server_config` (
  `enterprise_id`, `name`, `alias`, `description`, `enabled`,
  `transport_type`, `url`, `headers_json`, `auth_type`, `auth_config_json`,
  `advanced_config_json`, `status`, `create_by`, `update_by`
)
SELECT
  0,
  'web_search',
  '联网搜索',
  '平台样例 MCP：联网搜索（ClawAgent mcp_web_search），Agent 可 tools/call 取实时检索结果',
  1,
  'http-streamable',
  'http://10.212.70.23:8080/mcp-servers/search',
  '{}',
  'bearer',
  '{"token":"c54e3d50-14b1-419a-a112-3bdca96b3af0"}',
  '{"timeout":30,"retry_count":3,"retry_delay":1}',
  1,
  0,
  0
WHERE NOT EXISTS (
  SELECT 1 FROM `mcp_server_config`
  WHERE `enterprise_id` = 0 AND `name` = 'web_search' AND `status` = 1
);

-- 可选：绑定到指定数字人（把 @human_id 换成实际 digital_human.id 后取消注释）
-- INSERT INTO `mcp_human_binding` (
--   `human_id`, `mcp_server_id`, `enterprise_id`, `status`, `create_by`, `update_by`
-- )
-- SELECT
--   @human_id,
--   s.`id`,
--   0,
--   1,
--   0,
--   0
-- FROM `mcp_server_config` s
-- WHERE s.`enterprise_id` = 0 AND s.`name` = 'web_search' AND s.`status` = 1
--   AND NOT EXISTS (
--     SELECT 1 FROM `mcp_human_binding` b
--     WHERE b.`human_id` = @human_id AND b.`mcp_server_id` = s.`id`
--   );
