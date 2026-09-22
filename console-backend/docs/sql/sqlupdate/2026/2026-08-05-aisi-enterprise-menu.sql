-- 2026-08-05 管理端菜单：爱思企业（独立一级目录）
-- 设计：docs/私有化方案/2026-08-04-大客户私有化方案-归档v17.9.md §5.2.0
-- 前端：nxin-manage-back-ui views/aisi/** · component=aisi/{module}/index
-- 后端：/api/ent/v1/** · com.nxin.chatbot.enterprise
-- 说明：
--   1) 一级目录 title=爱思企业，path=aisi，component=Layout，parent_id=0
--   2) qlw_menu_id / pc_code 需在企联网权限中心建菜单后回填，否则动态路由可能被过滤
--   3) CAS/Apollo 鉴权需将 /api/ent/** 纳入与 /api/manage/** 相同的认证范围
--   4) 企业端业务环境：先 POST /api/ent/v1/biz-env/token 签发；菜单接口只传 X-Biz-Env-Token
--      （Home：groupId/enterpriseId 必有，factoryId/systems 有则传；服务端补 userId）

-- [2026-08-05] 一级目录：爱思企业
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '爱思企业', 1, 1, 0,
  'office-building', 'aisi', 'Layout',
  '', '', 0, 0, 1, 1, 30,
  0, '', '', '', 1,
  'system', 'system', '大客户私有化·企业编排台一级目录'
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
);

-- [2026-08-05] 二级：数字人管理
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '数字人管理', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1 LIMIT 1),
  'user', 'human', 'aisi/human/index',
  'aisi:human:list', '', 0, 0, 1, 2, 1,
  0, '', '', '', 1,
  'system', 'system', '详情 aisi/human/detail；禁新增'
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'human' AND `component` = 'aisi/human/index' AND `status` = 1
);

-- [2026-08-05] 二级：技能管理
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '技能管理', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1 LIMIT 1),
  'skill', 'skill', 'aisi/skill/index',
  'aisi:skill:list', '', 0, 0, 1, 2, 2,
  0, '', '', '', 1,
  'system', 'system', '领域=function'
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'skill' AND `component` = 'aisi/skill/index' AND `status` = 1
);

-- [2026-08-05] 二级：工具管理
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '工具管理', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1 LIMIT 1),
  'tool', 'tool', 'aisi/tool/index',
  'aisi:tool:list', '', 0, 0, 1, 2, 3,
  0, '', '', '', 1,
  'system', 'system', '领域=skill_detail'
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'tool' AND `component` = 'aisi/tool/index' AND `status` = 1
);

-- [2026-08-05] 二级：数据模型
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '数据模型', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1 LIMIT 1),
  'tree-table', 'datamodel', 'aisi/datamodel/index',
  'aisi:datamodel:list', '', 0, 0, 1, 2, 4,
  0, '', '', '', 1,
  'system', 'system', 'S5 占位；S6 完整'
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'datamodel' AND `component` = 'aisi/datamodel/index' AND `status` = 1
);

-- [2026-08-05] 二级：常用指令
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '常用指令', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1 LIMIT 1),
  'documentation', 'command', 'aisi/command/index',
  'aisi:command:list', '', 0, 0, 1, 2, 5,
  0, '', '', '', 1,
  'system', 'system', ''
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'command' AND `component` = 'aisi/command/index' AND `status` = 1
);

-- [2026-08-05] 二级：知识库
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '知识库', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1 LIMIT 1),
  'education', 'knowledge', 'aisi/knowledge/index',
  'aisi:knowledge:list', '', 0, 0, 1, 2, 6,
  0, '', '', '', 1,
  'system', 'system', ''
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'knowledge' AND `component` = 'aisi/knowledge/index' AND `status` = 1
);

-- [2026-08-05] 二级：数据分析
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '数据分析', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1 LIMIT 1),
  'chart', 'statistics', 'aisi/statistics/index',
  'aisi:statistics:list', '', 0, 0, 1, 2, 7,
  0, '', '', '', 1,
  'system', 'system', '接控额'
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'statistics' AND `component` = 'aisi/statistics/index' AND `status` = 1
);

-- [2026-08-05] 二级：MCP 服务
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  'MCP 服务', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1 LIMIT 1),
  'server', 'mcp', 'aisi/mcp/index',
  'aisi:mcp:list', '', 0, 0, 1, 2, 8,
  0, '', '', '', 1,
  'system', 'system', ''
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'mcp' AND `component` = 'aisi/mcp/index' AND `status` = 1
);

-- [2026-08-05] 二级：Agent 管理
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  'Agent 管理', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1 LIMIT 1),
  'robot', 'agent', 'aisi/agent/index',
  'aisi:agent:list', '', 0, 0, 1, 2, 9,
  0, '', '', '', 1,
  'system', 'system', ''
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'agent' AND `component` = 'aisi/agent/index' AND `status` = 1
);

-- [2026-08-05] 二级：模型配置
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '模型配置', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1 LIMIT 1),
  'cpu', 'model', 'aisi/model/index',
  'aisi:model:list', '', 0, 0, 1, 2, 10,
  0, '', '', '', 1,
  'system', 'system', '只读选用为主'
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0 AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'model' AND `component` = 'aisi/model/index' AND `status` = 1
);

-- 回填企联网菜单 ID 示例（权限中心建好后执行，替换占位值）：
-- UPDATE `sys_menu`
-- SET `qlw_menu_id` = '<权限中心一级菜单ID>',
--     `pc_code` = '<权限中心一级菜单ID>'
-- WHERE `path` = 'aisi' AND `component` = 'Layout' AND `parent_id` = 0;
-- UPDATE `sys_menu`
-- SET `qlw_menu_id` = '<权限中心二级菜单ID>',
--     `pc_code` = '<权限中心二级菜单ID>'
-- WHERE `component` = 'aisi/human/index';
