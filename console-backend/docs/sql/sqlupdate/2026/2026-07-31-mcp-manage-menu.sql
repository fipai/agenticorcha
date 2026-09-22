-- 2026-07-31 管理端菜单：MCP服务
-- 设计：docs/sdd/mcp/design/2026-07-31-mcp-server-enterprise-binding-design.md
-- 前端：nxin-manage-back-ui views/digital/mcp/index.vue · component=digital/mcp/index
-- 说明：
--   1) 挂在与「知识库管理」同级目录（默认取 knowledgeIndex 的 parent_id，一般为 37）
--   2) qlw_menu_id 需在企联网权限中心建菜单后回填，否则动态路由可能被过滤
--   3) 按钮权限字：mcp:server:add / edit / remove

-- [2026-07-31] 菜单：MCP服务
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  'MCP服务', 1, 1,
  COALESCE(
    (SELECT `parent_id` FROM `sys_menu` WHERE `path` = 'knowledgeIndex' AND `status` = 1 LIMIT 1),
    37
  ),
  'server', 'mcpIndex', 'digital/mcp/index',
  '', '', 0, 0, 1, 2, 20,
  0, '', '', '', 1,
  'system', 'system', 'MCP 企业/平台注册'
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'mcpIndex' AND `component` = 'digital/mcp/index' AND `status` = 1
);

-- [2026-07-31] 按钮：新增
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  'MCP服务(新增)', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'mcpIndex' AND `component` = 'digital/mcp/index' AND `status` = 1 LIMIT 1),
  '', '', '',
  'mcp:server:add', '', 0, 0, 1, 3, 1,
  0, '', NULL, '', 1,
  'system', 'system', ''
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'mcpIndex' AND `component` = 'digital/mcp/index' AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `permission` = 'mcp:server:add' AND `status` = 1
);

-- [2026-07-31] 按钮：编辑
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  'MCP服务(编辑)', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'mcpIndex' AND `component` = 'digital/mcp/index' AND `status` = 1 LIMIT 1),
  '', '', '',
  'mcp:server:edit', '', 0, 0, 1, 3, 2,
  0, '', NULL, '', 1,
  'system', 'system', ''
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'mcpIndex' AND `component` = 'digital/mcp/index' AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `permission` = 'mcp:server:edit' AND `status` = 1
);

-- [2026-07-31] 按钮：删除
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  'MCP服务(删除)', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'mcpIndex' AND `component` = 'digital/mcp/index' AND `status` = 1 LIMIT 1),
  '', '', '',
  'mcp:server:remove', '', 0, 0, 1, 3, 3,
  0, '', NULL, '', 1,
  'system', 'system', ''
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'mcpIndex' AND `component` = 'digital/mcp/index' AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `permission` = 'mcp:server:remove' AND `status` = 1
);

-- 回填企联网菜单 ID 示例（权限中心建好后执行，替换占位值）：
-- UPDATE `sys_menu`
-- SET `qlw_menu_id` = '<权限中心菜单ID>',
--     `pc_code` = '<权限中心菜单ID>'
-- WHERE `path` = 'mcpIndex' AND `component` = 'digital/mcp/index';
-- UPDATE `sys_menu` SET `pc_code` = CONCAT('<权限中心菜单ID>', ':2') WHERE `permission` = 'mcp:server:add';
-- UPDATE `sys_menu` SET `pc_code` = CONCAT('<权限中心菜单ID>', ':8') WHERE `permission` = 'mcp:server:edit';
-- UPDATE `sys_menu` SET `pc_code` = CONCAT('<权限中心菜单ID>', ':4') WHERE `permission` = 'mcp:server:remove';
