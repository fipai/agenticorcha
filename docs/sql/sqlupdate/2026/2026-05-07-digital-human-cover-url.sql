-- 数字人封面图（可选，默认空串）2026/05/07
ALTER TABLE `digital_human`
  ADD COLUMN `cover_url` VARCHAR(512) NULL DEFAULT '' COMMENT '封面图地址（可选，空串表示未配置）' AFTER `target_url`;
-- 技能资源绑定类型：1 仅工具 / 2 仅数据集 / 3 工具+数据集（预留，管理端本期不开放写入）
ALTER TABLE function_detail
    ADD COLUMN resource_bind_type TINYINT NULL DEFAULT 1
        COMMENT '1仅工具 2仅数据集 3工具+数据集(预留)' after is_farm_function;
