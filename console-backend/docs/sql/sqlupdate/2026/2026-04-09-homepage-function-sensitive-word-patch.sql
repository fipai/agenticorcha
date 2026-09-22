-- 2026-04-09 首页功能分类、敏感词相关字段补丁（原 01.sql）
-- 敏感词检测结果问题id可以为空
ALTER TABLE `sensitive_word_check_result` CHANGE `question_id` `question_id` VARCHAR(100) CHARSET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '问题ID';

-- 文件业务类型
ALTER TABLE `upload_file_info` ADD COLUMN `business_type` INT DEFAULT 0 NULL COMMENT '文件业务类型 1：敏感词' AFTER `type`;
-- 文件加密类型
ALTER TABLE `upload_file_info` ADD COLUMN `encryption_type` INT DEFAULT 0 NULL COMMENT '文件加密类型 0：不加密 1:AES' AFTER `business_type`;

-- 首页功能分类：类型（1 技能分类的分组 2 功能分类；广场与绑定仅展示 2） 2026/04/09 18:39:42
ALTER TABLE `homepage_function`
  ADD COLUMN `classification_type` INT NOT NULL DEFAULT 2 COMMENT '分类类型 1：功能分类的分类 2：功能分类' AFTER `order`;

-- 首页功能分类扩展绑定（多 bind_type、多 bind_value；当前 1=应用市场规格） 2026/04/09
CREATE TABLE `homepage_function_binding` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键id',
  `homepage_function_id` bigint NOT NULL COMMENT '首页功能分类id，关联 homepage_function.id',
  `bind_type` int NOT NULL COMMENT '绑定类型：1=应用市场规格 2=所属分组(homepage_function.id，且 classification_type=1)',
  `bind_value` varchar(64) NOT NULL COMMENT '绑定目标编码（含义由 bind_type 决定）',
  `sort` int NOT NULL DEFAULT '0' COMMENT '同一 homepage_function_id + bind_type 下排序，越小越靠前',
  `create_bo_id` bigint NOT NULL COMMENT '创建者boId',
  `update_bo_id` bigint NOT NULL COMMENT '更新者boId',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uni_hpf_bind_type_value` (`homepage_function_id`, `bind_type`, `bind_value`),
  KEY `idx_hpf_id_bind_type` (`homepage_function_id`, `bind_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='首页功能分类扩展绑定（多类型、多值）';

-- 功能外部资源绑定（如数据集），逻辑删；与 FunctionExternalBinding / FunctionExternalBindingDao.xml 一致 2026/04/10
CREATE TABLE `function_external_binding` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `function_id` BIGINT NOT NULL COMMENT '功能id',
  `binding_type` TINYINT NOT NULL COMMENT '绑定种类：1=数据集(DATASET) 2:新权限中心的功能id 等',
  `external_id` VARCHAR(128) NOT NULL COMMENT '外部资源主键（字符串）',
  `sort` INT DEFAULT '0' COMMENT '同一功能同类型下排序',
  `remark` VARCHAR(255) DEFAULT '' COMMENT '备注/扩展说明',
  `status` TINYINT NOT NULL DEFAULT '1' COMMENT '状态：1 正常 0 已删除（逻辑删）',
  `create_by` BIGINT UNSIGNED NOT NULL COMMENT '创建人id',
  `create_time` TIMESTAMP NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` BIGINT UNSIGNED NOT NULL COMMENT '更新人id',
  `update_time` TIMESTAMP NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_func_binding_type` (`function_id`,`binding_type`),
  KEY `idx_func_ext_identity` (`function_id`,`binding_type`,`external_id`)
) ENGINE=INNODB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='功能外部资源绑定';


-- 菜单中的“功能”->“技能” 2026/04/15 15:11:43
SELECT *, REPLACE(title, '功能', '技能') AS 替换后结果
FROM sys_menu
WHERE title LIKE '%功能%'; -- 只查包含该关键字的行

-- 批量替换字段中的关键字
UPDATE sys_menu
SET title = REPLACE(title, '功能', '技能')
WHERE title LIKE '%功能%';

-- 数字人功能明细：Skill 操作说明（Markdown，可选）2026/04/15
ALTER TABLE `function_detail`
  ADD COLUMN `instruction` TEXT NULL COMMENT 'Skill操作说明(Markdown)' AFTER `role_definition`;

-- 数字人角色定义：支持更长 Markdown（与接口校验上限一致 2000）2026/04/18
ALTER TABLE `digital_human`
  MODIFY COLUMN `definition` VARCHAR(2000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT '' COMMENT '角色定义（Markdown）';

-- 数字人：可选 Target URL（跳转或外链目标）；默认空串，非 NULL 2026/04/29
ALTER TABLE `digital_human`
  ADD COLUMN `target_url` VARCHAR(512) NOT NULL DEFAULT '' COMMENT 'Target URL（可选，空串表示未配置）' AFTER `background_url`;

-- 技能广场 function_property：角标文案、推荐位、虚拟订阅注释 2026/04/29
ALTER TABLE `function_property`
  ADD COLUMN `showcase_badge_text` VARCHAR(16) NOT NULL DEFAULT '' COMMENT '技能卡角标展示文案，空串表示不展示' AFTER `business_type_code`,
  ADD COLUMN `is_recommended` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否进入推荐技能区：0否 1是' AFTER `showcase_badge_text`,
  ADD COLUMN `recommend_update_time` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '推荐位刷新时间；新建默认当前时间，推荐区按此倒序' AFTER `is_recommended`;

ALTER TABLE `function_property`
  MODIFY COLUMN `virtual_num` INT NOT NULL DEFAULT 0 COMMENT '虚拟展示订阅数（后台维护，非真实订阅）';
