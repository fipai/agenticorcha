-- 审批门禁：产出物扣住 + DecisionOps 审批闭环。
--
-- 之前 agent 跑完就直接 SUCCEEDED / READY —— 人没参与，产出物就生效了。
-- 现在开了 requires_approval 的任务跑完停在 WAITING_APPROVAL / PENDING_APPROVAL，
-- 由 ApprovalGateJob 把决策提到 DecisionOps 等人批，批了才 READY。
--
-- tenant_uuid 必须落库：task_runs.tenant_id 存的是 slug（如 "1"），
-- 而 DecisionOps 要的是 JWT 里的 tenant_uuid（真 UUID），从 slug 推不出来。
-- 用 VARCHAR(64) 而不是 UUID 类型：开发/模拟环境的 tenant_uuid 未必是 UUID 形态，
-- 真正的 UUID 校验放在提交审批那一刻做。

ALTER TABLE task_definitions ADD COLUMN IF NOT EXISTS requires_approval BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE task_definitions ADD COLUMN IF NOT EXISTS tenant_uuid VARCHAR(64);

ALTER TABLE task_runs ADD COLUMN IF NOT EXISTS tenant_uuid VARCHAR(64);
ALTER TABLE task_runs ADD COLUMN IF NOT EXISTS approval_decision_id BIGINT;
ALTER TABLE task_runs ADD COLUMN IF NOT EXISTS approval_case_id UUID;
ALTER TABLE task_runs ADD COLUMN IF NOT EXISTS approval_submitted_at TIMESTAMPTZ;

-- 作业每轮扫「等审批」的 run，部分索引比全表扫便宜。
CREATE INDEX IF NOT EXISTS idx_task_runs_waiting_approval
    ON task_runs(status, created_at) WHERE status = 'WAITING_APPROVAL';

COMMENT ON COLUMN task_definitions.requires_approval IS '产出物扣住：跑完停在 WAITING_APPROVAL，人批后才 READY';
COMMENT ON COLUMN task_definitions.tenant_uuid IS 'DecisionOps 用的租户 UUID（JWT tenant_uuid claim），slug 推不出来';
COMMENT ON COLUMN task_runs.tenant_uuid IS '从任务定义继承的租户 UUID';
COMMENT ON COLUMN task_runs.approval_decision_id IS 'DecisionOps 的决策 id（Long，不是 UUID）';
COMMENT ON COLUMN task_runs.approval_case_id IS 'DecisionOps 的 case id（UUID）';
COMMENT ON COLUMN task_runs.approval_submitted_at IS '决策提交到 DecisionOps 的时刻';
