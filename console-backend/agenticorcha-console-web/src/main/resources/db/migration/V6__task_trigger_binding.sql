ALTER TABLE task_definitions ADD COLUMN IF NOT EXISTS trigger_spec TEXT;
ALTER TABLE task_definitions ADD COLUMN IF NOT EXISTS schedule_task_def_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_task_definitions_schedule
    ON task_definitions(schedule_task_def_id);
