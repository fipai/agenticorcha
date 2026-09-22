-- 2026-07-31 MCP 服务注册（企业/平台）与数字人绑定
-- 设计：docs/sdd/mcp/design/2026-07-31-mcp-server-enterprise-binding-design.md
-- 表：mcp_server_config, mcp_human_binding
-- 说明：复刻 WeKnora mcp_services；tenant/space → enterprise_id(0=平台)；去掉 is_builtin/stdio/oauth 落库

-- [2026-07-31] MCP 服务配置
CREATE TABLE IF NOT EXISTS `mcp_server_config` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `enterprise_id` bigint NOT NULL DEFAULT 0 COMMENT '企业ID，0=平台共享',
  `name` varchar(255) NOT NULL DEFAULT '' COMMENT '英文稳定标识（工具名前缀），企业内唯一，创建后不可改',
  `alias` varchar(255) NOT NULL DEFAULT '' COMMENT '展示别名，不限字符集，可改',
  `description` varchar(1024) NOT NULL DEFAULT '' COMMENT '描述',
  `enabled` tinyint NOT NULL DEFAULT 1 COMMENT '1启用 0禁用',
  `transport_type` varchar(32) NOT NULL DEFAULT 'http-streamable' COMMENT 'sse / http-streamable',
  `url` varchar(512) NOT NULL DEFAULT '' COMMENT 'MCP endpoint',
  `headers_json` text COMMENT '额外 HTTP headers JSON object',
  `auth_type` varchar(32) NOT NULL DEFAULT 'none' COMMENT 'none / api_key / bearer',
  `auth_config_json` text COMMENT '认证配置 JSON（含密钥；API 响应脱敏）',
  `advanced_config_json` text COMMENT '高级配置 JSON：timeout/retry_count/retry_delay',
  `status` tinyint NOT NULL DEFAULT 1 COMMENT '1正常 0删除',
  `create_by` bigint NOT NULL DEFAULT 0 COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint NOT NULL DEFAULT 0 COMMENT '更新人',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mcp_enterprise_name` (`enterprise_id`, `name`),
  KEY `idx_mcp_enterprise_enabled` (`enterprise_id`, `enabled`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MCP 服务注册表（企业/平台）';

-- [2026-07-31] 数字人 ↔ MCP 绑定
CREATE TABLE IF NOT EXISTS `mcp_human_binding` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `human_id` bigint NOT NULL COMMENT 'digital_human.id',
  `mcp_server_id` bigint NOT NULL COMMENT 'mcp_server_config.id',
  `enterprise_id` bigint NOT NULL DEFAULT 0 COMMENT '绑定落库时 MCP 归属企业（0=平台），防串租户校验',
  `status` tinyint NOT NULL DEFAULT 1 COMMENT '1正常 0删除',
  `create_by` bigint NOT NULL DEFAULT 0 COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` bigint NOT NULL DEFAULT 0 COMMENT '更新人',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mcp_human_server` (`human_id`, `mcp_server_id`),
  KEY `idx_mcp_binding_server` (`mcp_server_id`),
  KEY `idx_mcp_binding_human` (`human_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数字人-MCP 绑定';
