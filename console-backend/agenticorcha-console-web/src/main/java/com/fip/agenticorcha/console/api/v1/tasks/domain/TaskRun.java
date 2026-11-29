package com.fip.agenticorcha.console.api.v1.tasks.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "task_runs")
@Getter
@Setter
public class TaskRun {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "task_definition_id", nullable = false)
    private UUID taskDefinitionId;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "idempotency_key", nullable = false, length = 256)
    private String idempotencyKey;

    @Column(name = "trigger_source", nullable = false, length = 64)
    private String triggerSource;

    @Column(name = "agent_version", length = 128)
    private String agentVersion;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "reviewed_by", length = 128)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "review_reason", columnDefinition = "TEXT")
    private String reviewReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * 租户 UUID（JWT {@code tenant_uuid} claim）—— 从任务定义继承。
     *
     * <p>{@code tenantId} 是 slug，DecisionOps 只认 UUID。审批门禁的作业要在
     * 没有请求上下文的后台线程里调 DecisionOps，只能靠这一列。
     */
    @Column(name = "tenant_uuid", length = 64)
    private String tenantUuid;

    /** DecisionOps 的决策 id（Long —— DecisionOps 的 decision 主键是自增整数，不是 UUID）。 */
    @Column(name = "approval_decision_id")
    private Long approvalDecisionId;

    /** DecisionOps 的 case id（UUID）。 */
    @Column(name = "approval_case_id")
    private UUID approvalCaseId;

    /** 决策提交到 DecisionOps 的时刻 —— 与 {@code approvalDecisionId} 同时写。 */
    @Column(name = "approval_submitted_at")
    private Instant approvalSubmittedAt;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = Instant.now();
        if (status == null) status = TaskStatus.PENDING.name();
    }
}
