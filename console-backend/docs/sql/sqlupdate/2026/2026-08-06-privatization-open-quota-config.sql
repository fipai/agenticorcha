-- 2026-08-06 平台端：产品开通主档 + 用量控额 + 租户系统配置
-- 设计：docs/私有化方案/2026-08-04-大客户私有化方案-归档v17.9.md §5.1 / §11.1
--       docs/sdd/digital/statistics/2026-07-28-org-usage-quota-design.md
--       docs/sdd/privatization/design/2026-08-06-platform-open-quota-config-design.md
--       docs/sdd/privatization/design/2026-08-11-org-product-activation-billing-validity.md
-- 表：org_product_activation, org_usage_activation, org_usage_quota_config, org_tenant_system_config
-- 测试产品 ID（大脑-only）：2608060929265766701
-- 说明：
--   1) scope_type 用 GROUP / ENTERPRISE（对齐 D01/D02；控额早期稿 BLOC 废弃）
--   2) 产品套餐开通 ≠ 技能 activation_record；亦 ≠ 纯用量开通语义，但停用规格须同步停控额
--   3) 应用市场外部单号存 external_order_no；运行态以本地主档为准（D08）
--   4) 本文件为建表完整版（含 2026-08-11 计费/有效期字段、package_id）；已建库用增量 ALTER 脚本补齐

-- [2026-08-06] 产品规格开通主档（完整版：含 is_free / trial_day / valid_until / customer_id）
CREATE TABLE IF NOT EXISTS `org_product_activation` (
  `id`                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `scope_type`          VARCHAR(16)  NOT NULL COMMENT 'GROUP / ENTERPRISE',
  `scope_id`            VARCHAR(64)  NOT NULL COMMENT '集团ID或企业ID',
  `scope_name`          VARCHAR(128) NOT NULL DEFAULT '' COMMENT '名称快照',
  `parent_group_id`     VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '企业开通时冗余所属集团',
  `product_code`        VARCHAR(64)  NOT NULL COMMENT '应用市场产品/规格 ID',
  `product_name`        VARCHAR(128) NOT NULL DEFAULT '' COMMENT '产品名称快照',
  `menu_package_id`     VARCHAR(64)  NOT NULL DEFAULT 'PKG_BRAIN_ONLY' COMMENT '菜单包 ID（D05）',
  `external_order_no`   VARCHAR(128) NOT NULL DEFAULT '' COMMENT '应用市场外部开通单号；本地占位 LOCAL-*',
  `is_free`             TINYINT      NOT NULL DEFAULT 1 COMMENT '1免费 0付费/计期',
  `trial_day`           INT          NOT NULL DEFAULT 0 COMMENT '开通天数快照；免费为0',
  `valid_until`         DATETIME     NULL COMMENT 'NULL=永久；非空=截止时刻（含当日）',
  `customer_id`         BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '开通人用户中心ID（应用市场customerId）',
  `status`              TINYINT      NOT NULL DEFAULT 1 COMMENT '1已开通有效 0停用',
  `quota_grant_status`  VARCHAR(32)  NOT NULL DEFAULT 'GRANTED' COMMENT 'GRANTED / PENDING_QUOTA',
  `remark`              VARCHAR(255) NOT NULL DEFAULT '' COMMENT '备注',
  `activated_by`        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '开通操作人',
  `activated_by_name`   VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '开通人姓名快照',
  `activated_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '开通时间',
  `create_by`           BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `update_by`           BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `create_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scope_product` (`scope_type`, `scope_id`, `product_code`),
  KEY `idx_status_activated` (`status`, `activated_at`),
  KEY `idx_product_code` (`product_code`),
  KEY `idx_external_order` (`external_order_no`),
  KEY `idx_parent_group` (`parent_group_id`),
  KEY `idx_valid_until` (`valid_until`),
  KEY `idx_is_free` (`is_free`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='集团/企业产品规格开通主档（D08）';

-- [2026-08-06] 用量控额开通主档
CREATE TABLE IF NOT EXISTS `org_usage_activation` (
  `id`                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `product_activation_id`   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '关联产品开通主档；0=独立授额',
  `scope_type`              VARCHAR(16)  NOT NULL COMMENT 'GROUP / ENTERPRISE',
  `scope_id`                VARCHAR(64)  NOT NULL COMMENT '集团ID或企业ID',
  `scope_name`              VARCHAR(128) NOT NULL DEFAULT '' COMMENT '名称快照',
  `parent_group_id`         VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '企业开通时冗余所属集团',
  `product_code`            VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '对账：产品/规格 ID',
  `external_order_no`       VARCHAR(128) NOT NULL DEFAULT '' COMMENT '对账：外部开通单号',
  `status`                  TINYINT      NOT NULL DEFAULT 1 COMMENT '1已开通有效 0停用/关闭',
  `remark`                  VARCHAR(255) NOT NULL DEFAULT '' COMMENT '备注',
  `activated_by`            BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '开通操作人',
  `activated_by_name`       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '开通人姓名快照',
  `activated_at`            DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '开通时间',
  `create_by`               BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `update_by`               BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `create_time`             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scope` (`scope_type`, `scope_id`),
  KEY `idx_product_activation` (`product_activation_id`),
  KEY `idx_status_activated` (`status`, `activated_at`),
  KEY `idx_parent_group` (`parent_group_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='集团/企业用量控额开通主档';

-- [2026-08-06] 配额配置行（完整版：含 package_id，兼容 activation_id）
CREATE TABLE IF NOT EXISTS `org_usage_quota_config` (
  `id`                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `activation_id`       BIGINT UNSIGNED NOT NULL COMMENT '关联 org_usage_activation.id（兼容旧链路）',
  `package_id`          BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '关联 org_usage_quota_package.id；0=未挂包',
  `scope_type`          VARCHAR(16)  NOT NULL COMMENT '冗余：GROUP / ENTERPRISE',
  `scope_id`            VARCHAR(64)  NOT NULL COMMENT '冗余 scope_id',
  `metric_type`         VARCHAR(32)  NOT NULL COMMENT 'REQUEST_COUNT / TOKEN_TOTAL / TOKEN_INPUT / TOKEN_OUTPUT',
  `window_kind`         VARCHAR(16)  NOT NULL COMMENT 'DAY / MONTH / TOTAL（累计总额，不重置）',
  `limit_value`         BIGINT       NOT NULL COMMENT '硬上限',
  `soft_limit`          BIGINT       NULL COMMENT '软阈值；空表示不告警',
  `policy_on_exceed`    VARCHAR(32)  NOT NULL DEFAULT 'REJECT' COMMENT 'REJECT / NOTIFY_ONLY',
  `enabled`             TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '行级启停',
  `create_by`           BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `update_by`           BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `create_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_activation_metric_window` (`activation_id`, `metric_type`, `window_kind`),
  KEY `idx_scope_metric` (`scope_type`, `scope_id`, `metric_type`, `enabled`),
  KEY `idx_package_id` (`package_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开通对象配额明细';

-- [2026-08-06] 租户系统配置（权限模式 + 数字人初始化结果等）
CREATE TABLE IF NOT EXISTS `org_tenant_system_config` (
  `id`                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `product_activation_id`   BIGINT UNSIGNED NOT NULL COMMENT '关联产品开通主档',
  `scope_type`              VARCHAR(16)  NOT NULL COMMENT 'GROUP / ENTERPRISE',
  `scope_id`                VARCHAR(64)  NOT NULL COMMENT '集团ID或企业ID',
  `permission_mode`         VARCHAR(32)  NOT NULL DEFAULT 'legacy' COMMENT 'legacy / data-space',
  `auth_mode`               VARCHAR(32)  NOT NULL DEFAULT 'CAS' COMMENT 'CAS / LDAP / IdP / local',
  `datahub_mode`            VARCHAR(32)  NOT NULL DEFAULT 'off' COMMENT 'off / external-tool / builtin',
  `metrics_mode`            VARCHAR(32)  NOT NULL DEFAULT 'off' COMMENT 'off / builtin',
  `kb_engine`               VARCHAR(32)  NOT NULL DEFAULT '' COMMENT 'zsk / ragflow；空=环境默认',
  `data_space_id`           VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '数据空间绑定（B/C）',
  `attr_switches_json`      VARCHAR(1024) NOT NULL DEFAULT '{}' COMMENT '企业数字人属性管理开关 JSON',
  `human_init_status`       VARCHAR(32)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / DONE / FAILED',
  `human_id`                BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '初始化数字人主键',
  `remark`                  VARCHAR(255) NOT NULL DEFAULT '',
  `create_by`               BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `update_by`               BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `create_time`             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_product_activation` (`product_activation_id`),
  KEY `idx_scope` (`scope_type`, `scope_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户系统配置（开通台③）';

-- [2026-08-06] 运营台菜单：开通配置（平台端，不进租户产品包）
INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '开通配置', 1, 1,
  COALESCE(
    (SELECT `parent_id` FROM `sys_menu` WHERE `path` = 'knowledgeIndex' AND `status` = 1 LIMIT 1),
    37
  ),
  'shopping', 'privatizationOpen', 'digital/privatization/open/index',
  'privatization:open:list', '', 0, 0, 1, 2, 25,
  0, '', '', '', 1,
  'system', 'system', '平台端：开通·授额度·系统配置'
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `path` = 'privatizationOpen' AND `component` = 'digital/privatization/open/index' AND `status` = 1
);

INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '开通配置(开通)', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'privatizationOpen' AND `component` = 'digital/privatization/open/index' AND `status` = 1 LIMIT 1),
  '', '', '',
  'privatization:open:open', '', 0, 0, 1, 3, 1,
  0, '', NULL, '', 1,
  'system', 'system', ''
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'privatizationOpen' AND `component` = 'digital/privatization/open/index' AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `permission` = 'privatization:open:open' AND `status` = 1
);

INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '开通配置(改额)', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'privatizationOpen' AND `component` = 'digital/privatization/open/index' AND `status` = 1 LIMIT 1),
  '', '', '',
  'privatization:open:quota', '', 0, 0, 1, 3, 2,
  0, '', NULL, '', 1,
  'system', 'system', ''
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'privatizationOpen' AND `component` = 'digital/privatization/open/index' AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `permission` = 'privatization:open:quota' AND `status` = 1
);

INSERT INTO `sys_menu` (
  `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`,
  `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`,
  `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`,
  `create_by`, `update_by`, `remark`
)
SELECT
  '开通配置(系统配置)', 1, 1,
  (SELECT `id` FROM `sys_menu` WHERE `path` = 'privatizationOpen' AND `component` = 'digital/privatization/open/index' AND `status` = 1 LIMIT 1),
  '', '', '',
  'privatization:open:config', '', 0, 0, 1, 3, 3,
  0, '', NULL, '', 1,
  'system', 'system', ''
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `path` = 'privatizationOpen' AND `component` = 'digital/privatization/open/index' AND `status` = 1
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `permission` = 'privatization:open:config' AND `status` = 1
);

-- 回填企联网菜单 ID / 按钮操作码（权限中心建好后执行，否则 v-hasPermi 无权限字）：
-- UPDATE `sys_menu`
-- SET `qlw_menu_id` = '<权限中心菜单ID>',
--     `pc_code` = '<权限中心菜单ID>'
-- WHERE `path` = 'privatizationOpen' AND `component` = 'digital/privatization/open/index';
-- UPDATE `sys_menu` SET `pc_code` = CONCAT('<权限中心菜单ID>', ':2') WHERE `permission` = 'privatization:open:open';
-- UPDATE `sys_menu` SET `pc_code` = CONCAT('<权限中心菜单ID>', ':8') WHERE `permission` = 'privatization:open:quota';
-- UPDATE `sys_menu` SET `pc_code` = CONCAT('<权限中心菜单ID>', ':4') WHERE `permission` = 'privatization:open:config';
-- 亦可执行增量脚本：docs/sql/sqlupdate/2026/2026-08-06-privatization-open-menu-pc-code.sql
