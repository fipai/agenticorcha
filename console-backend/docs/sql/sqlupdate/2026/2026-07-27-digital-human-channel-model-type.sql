-- [2026-07-27] 数字人通道绑定：每绑定独立 model_type（与 llm_config.model_type 对齐）
-- 枚举：1-官方模型 2-AI中台 3-自建模型
ALTER TABLE `digital_human_channel`
  ADD COLUMN `model_type` TINYINT NOT NULL DEFAULT 1 COMMENT '模型来源类型：1-官方模型 2-AI中台 3-自建模型' AFTER `model_name`;
