package com.fip.agenticorcha.console.api.v1.tasks.domain;

/**
 * 任务执行状态。
 *
 * <p>{@link #WAITING_APPROVAL} 与 {@link #WAITING_REVIEW} <b>刻意不合并</b>：
 * 前者是「产出物扣住，要 DecisionOps 批」，后者是「产出物给人看，人在本系统里过一眼」。
 * 合并会破坏 {@code decideReview} 的既有语义 —— 两种门禁的作用域、时间线、失败处理都不同。
 */
public enum TaskStatus {
    DRAFT, ENABLED, DISABLED, PENDING, RUNNING, WAITING_REVIEW, WAITING_APPROVAL,
    SUCCEEDED, PARTIAL_SUCCESS, FAILED, TIMED_OUT, CANCELED
}
