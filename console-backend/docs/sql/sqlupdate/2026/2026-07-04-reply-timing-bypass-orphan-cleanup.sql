-- 清理定时任务立即执行 bypass 遗留的「Bypass / 未进通道 / 30min 超时」脏数据
-- 特征：entry_point=bypass 且 channel_start_ms=0 且 timing_status=3（超时）
-- 执行前请先在测试库核对影响行数

-- 预览
SELECT question_id, entry_point, channel_start_ms, total_ms, timing_status, create_time
FROM chat_message_reply_timing
WHERE entry_point = 'bypass'
  AND (channel_start_ms IS NULL OR channel_start_ms = 0)
  AND timing_status = 3
ORDER BY create_time DESC
LIMIT 100;

-- 将超时脏数据标记为中断（timing_status=4），便于统计排除
UPDATE chat_message_reply_timing
SET timing_status = 4,
    end_event = 'schedule-bypass-orphan-cleanup',
    update_time = NOW()
WHERE entry_point = 'bypass'
  AND (channel_start_ms IS NULL OR channel_start_ms = 0)
  AND timing_status = 3;
