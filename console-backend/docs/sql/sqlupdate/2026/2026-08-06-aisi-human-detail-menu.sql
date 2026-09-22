-- 2026-08-06 爱思企业：数字人详情隐藏路由
-- 前端跳转 /aisi/human/detail?id=

INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '数字人详情', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'human' AND `component` = 'aisi/human/index' AND `status` = 1 LIMIT 1),
  '', 'detail', 'aisi/human/detail',
  'aisi:human:list', '', 1, 1, 1, 2, 1,
  0, '', '', '', 1,
  'system', 'system', '隐藏详情页；activeMenu=/aisi/human'
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'human' AND `component` = 'aisi/human/index' AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `component` = 'aisi/human/detail' AND `status` = 1
);
