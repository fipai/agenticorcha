package com.nxin.chatbot.schedule.support;

import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;

import java.util.Date;

/**
 * 多执行人错位：{@code batchSpanSeconds} 为同批次<strong>总跨度</strong>（如默认 30s），
 * 按执行人数均分步进间隔 {@code interval = span / (N - 1)}。
 */
public final class ScheduleStaggerPlanner {

    private ScheduleStaggerPlanner() {
    }

    /**
     * @param batchSpanSeconds 同批次总错位时长（秒）；≤0 或仅 1 人时不偏移
     * @param executorCount    本批次执行人数
     */
    public static Date applyStagger(Date basePlan, int staggerIndex, int executorCount, int batchSpanSeconds) {
        if (basePlan == null || staggerIndex <= 0) {
            return basePlan;
        }
        long offsetMs = offsetMs(staggerIndex, executorCount, batchSpanSeconds);
        if (offsetMs <= 0) {
            return basePlan;
        }
        return new Date(basePlan.getTime() + offsetMs);
    }

    public static long resolveIntervalMs(int batchSpanSeconds, int executorCount) {
        if (batchSpanSeconds <= 0 || executorCount <= 1) {
            return 0L;
        }
        return (long) batchSpanSeconds * 1000L / (executorCount - 1);
    }

    public static long batchSpanMs(int batchSpanSeconds, int executorCount) {
        if (batchSpanSeconds <= 0 || executorCount <= 1) {
            return 0L;
        }
        return (long) batchSpanSeconds * 1000L;
    }

    public static long offsetMs(int staggerIndex, int executorCount, int batchSpanSeconds) {
        if (staggerIndex <= 0 || batchSpanSeconds <= 0 || executorCount <= 1) {
            return 0L;
        }
        return (long) staggerIndex * resolveIntervalMs(batchSpanSeconds, executorCount);
    }

    /**
     * @param batchSpanSeconds 同批次总跨度上限校验；二人时步进间隔等于该值，另受 maxIntervalSeconds 约束
     */
    public static void validateSpan(int executorCount, int batchSpanSeconds, int maxSpanSeconds, int maxIntervalSeconds) {
        if (executorCount <= 1 || batchSpanSeconds <= 0) {
            return;
        }
        if (batchSpanSeconds > maxSpanSeconds) {
            throw new NonRetryableScheduleException(
                    "executor_stagger_seconds（批次总跨度）不能超过 " + maxSpanSeconds + " 秒");
        }
        long intervalMs = resolveIntervalMs(batchSpanSeconds, executorCount);
        if (intervalMs > (long) maxIntervalSeconds * 1000L) {
            throw new NonRetryableScheduleException(
                    "错位步进间隔不能超过 " + maxIntervalSeconds + " 秒，请缩短批次跨度或减少执行人数");
        }
    }
}
