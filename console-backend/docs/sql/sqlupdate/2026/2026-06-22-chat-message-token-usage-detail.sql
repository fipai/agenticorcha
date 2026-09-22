-- [2026-06-22] chat_message_token 扩展 token 明细字段（仅 request 层入库）

ALTER TABLE chat_message_token
  ADD COLUMN input_token_num       BIGINT NOT NULL DEFAULT 0 COMMENT '输入 token 数' AFTER token_num,
  ADD COLUMN output_token_num      BIGINT NOT NULL DEFAULT 0 COMMENT '输出 token 数' AFTER input_token_num,
  ADD COLUMN cache_hit_token_num   BIGINT NOT NULL DEFAULT 0 COMMENT '缓存命中 token 数' AFTER output_token_num,
  ADD COLUMN cache_miss_token_num  BIGINT NOT NULL DEFAULT 0 COMMENT '缓存未命中 token 数' AFTER cache_hit_token_num,
  ADD COLUMN cache_write_token_num BIGINT NOT NULL DEFAULT 0 COMMENT '缓存写入 token 数' AFTER cache_miss_token_num,
  ADD COLUMN thread_id             VARCHAR(128) NOT NULL DEFAULT '' COMMENT '上游 thread_id' AFTER cache_write_token_num,
  ADD COLUMN channel_source        VARCHAR(32) NOT NULL DEFAULT '' COMMENT '通道: zxh2/fast/openclaw' AFTER thread_id;

ALTER TABLE chat_message_token
  ADD UNIQUE KEY uk_question_model (question_id, model_name);
