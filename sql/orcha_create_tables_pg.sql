-- =====================================================================
-- AgenticOrcha chat persistence: 在 RDS PostgreSQL 建 chat_msg + chat_log 表
-- 2026-09-11 把 orcha-direct-llm 从 docker MySQL 切到 RDS PG(沿用旧空库 'datacognis')
--
-- 连接参数(沿用 RDS 已有的):
--   host=pgm-2ze834z5bs28y31fvo.pg.rds.aliyuncs.com port=5432
--   user=fipai password=<从 ~/.pgpass 读> database=datacognis
--
-- 字段对齐 SQLModel ORM:
--   workflow/direct_llm/models/chat_msg.py
--   workflow/direct_llm/models/chat_log.py
--
-- 关键差异 vs MySQL 版:
--   - env / tools / msg: VARCHAR -> JSONB(支持 JSON 查询 + GIN 索引,比 JSON 字符串快)
--   - knowledge: sa_type=JSON ->  PG 上自动是 JSONB
--   - create_time: DATETIME -> TIMESTAMPTZ(带时区,跨区部署安全)
--   - chat_log.id: BIGINT AUTO_INCREMENT -> BIGSERIAL(等同于 BIGINT GENERATED ALWAYS AS IDENTITY)
--   - PG 不支持 MySQL 行内 COMMENT '...',改用 COMMENT ON COLUMN ... IS '...'
-- =====================================================================

-- 切到目标库(脚本运行时连的就是这个 db;这里再 SET 一次保险)
\connect datacognis

-- ---------------------------------------------------------------------
-- chat_msg: 一次完整对话快照 (按 conversation_id 维度存整个 msg 列表)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS chat_msg (
    id          VARCHAR(64)    PRIMARY KEY,
    env         JSONB          NULL,
    llm_id      INTEGER        NOT NULL DEFAULT 0,
    temperature DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    tools       JSONB          NULL,
    knowledge   JSONB          NULL,
    msg         JSONB          NULL
);

COMMENT ON TABLE  chat_msg                 IS '会话快照 (App 端 upsert 整段对话)';
COMMENT ON COLUMN chat_msg.id              IS '会话ID (UUID, app 端生成)';
COMMENT ON COLUMN chat_msg.env             IS 'Env 对象 JSON';
COMMENT ON COLUMN chat_msg.llm_id          IS '大模型ID (llm_config.id 逻辑外键)';
COMMENT ON COLUMN chat_msg.temperature     IS '采样温度';
COMMENT ON COLUMN chat_msg.tools           IS '工具列表 JSON';
COMMENT ON COLUMN chat_msg.knowledge       IS '知识库 JSON';
COMMENT ON COLUMN chat_msg.msg             IS '消息列表 JSON';

-- 按 llm_id 查常用 -> 加索引
CREATE INDEX IF NOT EXISTS idx_chat_msg_llm_id ON chat_msg (llm_id);

-- ---------------------------------------------------------------------
-- chat_log: 单步日志 (每次 LLM 调用写一行,可观测 + token 成本归集)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS chat_log (
    id              BIGSERIAL    PRIMARY KEY,
    conversation_id VARCHAR(64)  NOT NULL,
    stage           VARCHAR(64)  NOT NULL DEFAULT '',
    agent_name      VARCHAR(128) NOT NULL DEFAULT '',
    prompt          VARCHAR(1024) NOT NULL DEFAULT '',
    content         VARCHAR(1024) NOT NULL DEFAULT '',
    answer          VARCHAR(1024) NOT NULL DEFAULT '',
    create_time     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE  chat_log                  IS '会话操作日志 (按 LLM 调用维度,append-only)';
COMMENT ON COLUMN chat_log.id               IS '日志自增ID';
COMMENT ON COLUMN chat_log.conversation_id  IS '会话ID';
COMMENT ON COLUMN chat_log.stage            IS '阶段描述 (例:快速回复通道)';
COMMENT ON COLUMN chat_log.agent_name       IS 'agent 名称';
COMMENT ON COLUMN chat_log.prompt           IS 'prompt 截断';
COMMENT ON COLUMN chat_log.content          IS '用户输入截断';
COMMENT ON COLUMN chat_log.answer           IS '模型回复截断';
COMMENT ON COLUMN chat_log.create_time      IS '创建时间 (DB 端 NOW)';

-- 按会话回溯 (最高频查询)
CREATE INDEX IF NOT EXISTS idx_chat_log_conv ON chat_log (conversation_id);

-- 按时间排序拉取 (dashboard)
CREATE INDEX IF NOT EXISTS idx_chat_log_time ON chat_log (create_time DESC);

-- 按 agent 维度统计
CREATE INDEX IF NOT EXISTS idx_chat_log_agent ON chat_log (agent_name, create_time);

-- =====================================================================
-- 验证:跑完查下
--   \dt+ chat_*
--   SELECT
--       tablename, pg_size_pretty(pg_total_relation_size('public.' || tablename)) AS size
--   FROM pg_tables WHERE tablename LIKE 'chat_%';
--   \d chat_log   -- 看索引是否建好
-- =====================================================================
