-- 2026-08-06 开通配置台：补齐按钮 pc_code（菜单建设不全导致 v-hasPermi 无权限字）
-- 背景：
--   页面菜单 type=2 已有 permission=privatization:open:list，可进页；
--   按钮 type=3（open/quota/config）若 pc_code 为空，权限包不会下发，前端按钮被 v-hasPermi 删除。
-- 约定（同知识库）：
--   开通 :2 · 改额 :8 · 系统配置 :4
-- 前置：开通配置页须已回填企联网 qlw_menu_id（权限中心建菜单后写入）。

-- [2026-08-06] 若页面已有 qlw_menu_id，自动给三个按钮补 pc_code
UPDATE `sys_menu` b
INNER JOIN `sys_menu` p
  ON b.`parent_id` = p.`id`
 AND p.`path` = 'privatizationOpen'
 AND p.`component` = 'digital/privatization/open/index'
 AND p.`status` = 1
 AND IFNULL(p.`qlw_menu_id`, '') <> ''
SET b.`pc_code` = CONCAT(p.`qlw_menu_id`, ':2')
WHERE b.`permission` = 'privatization:open:open'
  AND b.`status` = 1;

UPDATE `sys_menu` b
INNER JOIN `sys_menu` p
  ON b.`parent_id` = p.`id`
 AND p.`path` = 'privatizationOpen'
 AND p.`component` = 'digital/privatization/open/index'
 AND p.`status` = 1
 AND IFNULL(p.`qlw_menu_id`, '') <> ''
SET b.`pc_code` = CONCAT(p.`qlw_menu_id`, ':8')
WHERE b.`permission` = 'privatization:open:quota'
  AND b.`status` = 1;

UPDATE `sys_menu` b
INNER JOIN `sys_menu` p
  ON b.`parent_id` = p.`id`
 AND p.`path` = 'privatizationOpen'
 AND p.`component` = 'digital/privatization/open/index'
 AND p.`status` = 1
 AND IFNULL(p.`qlw_menu_id`, '') <> ''
SET b.`pc_code` = CONCAT(p.`qlw_menu_id`, ':4')
WHERE b.`permission` = 'privatization:open:config'
  AND b.`status` = 1;

-- 若页面尚无 qlw_menu_id，先在企联网权限中心建菜单并授权（含新增/编辑/删除等操作码），再执行：
-- UPDATE `sys_menu`
-- SET `qlw_menu_id` = '<权限中心菜单ID>',
--     `pc_code` = '<权限中心菜单ID>'
-- WHERE `path` = 'privatizationOpen' AND `component` = 'digital/privatization/open/index' AND `status` = 1;
-- UPDATE `sys_menu` SET `pc_code` = CONCAT('<权限中心菜单ID>', ':2') WHERE `permission` = 'privatization:open:open';
-- UPDATE `sys_menu` SET `pc_code` = CONCAT('<权限中心菜单ID>', ':8') WHERE `permission` = 'privatization:open:quota';
-- UPDATE `sys_menu` SET `pc_code` = CONCAT('<权限中心菜单ID>', ':4') WHERE `permission` = 'privatization:open:config';
-- 改完后重新登录（或清菜单缓存）使 permissions 生效。
