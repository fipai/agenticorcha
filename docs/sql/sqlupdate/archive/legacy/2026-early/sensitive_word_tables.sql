-- 敏感词策略表
CREATE TABLE `sensitive_word_strategy` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `strategy_name` varchar(50) NOT NULL COMMENT '策略名称',
  `strategy_code` varchar(50) NOT NULL COMMENT '策略编码（唯一）',
  `description` varchar(200) DEFAULT '' COMMENT '策略描述',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '状态：0-禁用，1-启用',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `create_name` varchar(20) NOT NULL DEFAULT '' COMMENT '创建人名称',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `update_name` varchar(20) NOT NULL DEFAULT '' COMMENT '更新人名称',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_strategy_code` (`strategy_code`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='敏感词策略表';

-- 敏感词表
CREATE TABLE `sensitive_word` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `word` varchar(100) NOT NULL COMMENT '敏感词',
  `strategy_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '策略ID，0表示全局策略',
  `word_type` tinyint NOT NULL DEFAULT '1' COMMENT '词类型：1-明确敏感词（拒绝），2-疑似敏感词（待审核）',
  `level` tinyint NOT NULL DEFAULT '1' COMMENT '敏感级别：1-低，2-中，3-高',
  `match_type` tinyint NOT NULL DEFAULT '1' COMMENT '匹配类型：1-精确匹配，2-模糊匹配（包含），3-正则匹配',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '状态：0-禁用，1-启用',
  `remark` varchar(200) DEFAULT '' COMMENT '备注',
  `create_by` bigint unsigned NOT NULL COMMENT '创建人ID',
  `create_name` varchar(20) NOT NULL DEFAULT '' COMMENT '创建人名称',
  `update_by` bigint unsigned NOT NULL COMMENT '更新人ID',
  `update_name` varchar(20) NOT NULL DEFAULT '' COMMENT '更新人名称',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_strategy_word` (`strategy_id`, `word`),
  KEY `idx_word_type` (`word_type`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='敏感词表';

-- 敏感词识别结果记录表
CREATE TABLE `sensitive_word_check_result` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `question_id` varchar(100) NOT NULL COMMENT '问题ID',
  `conversation_id` varchar(100) DEFAULT '' COMMENT '会话ID',
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `digital_human_code` varchar(25) DEFAULT '' COMMENT '数字人编码',
  `question_content` text NOT NULL COMMENT '问题内容',
  `strategy_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '使用的策略ID',
  `check_result` tinyint NOT NULL COMMENT '识别结果：1-通过，2-疑似，3-拒绝',
  `matched_words` text COMMENT '匹配到的敏感词（JSON数组）',
  `matched_count` int NOT NULL DEFAULT '0' COMMENT '匹配到的敏感词数量',
  `check_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '校验时间',
  `ip_address` varchar(50) DEFAULT '' COMMENT '用户IP地址',
  `location_info` varchar(100) DEFAULT '' COMMENT '地理位置信息',
  PRIMARY KEY (`id`),
  KEY `idx_question_id` (`question_id`),
  KEY `idx_conversation_id` (`conversation_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_check_result` (`check_result`),
  KEY `idx_check_time` (`check_time`),
  KEY `idx_strategy_result` (`strategy_id`, `check_result`, `check_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='敏感词识别结果记录表';
