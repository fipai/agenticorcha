package com.fip.agenticorcha.console.api.v1.tasks.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "task_definitions")
@Getter
@Setter
public class TaskDefinition {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String goal;

    @Column(name = "task_type", nullable = false, length = 32)
    private String taskType;

    @Column(name = "trigger_type", nullable = false, length = 32)
    private String triggerType;

    @Column(name = "trigger_spec", columnDefinition = "TEXT")
    private String triggerSpec;

    @Column(name = "schedule_task_def_id")
    private Long scheduleTaskDefId;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "agent_id", nullable = false, length = 64)
    private String agentId;

    @Column(name = "input_spec", columnDefinition = "TEXT")
    private String inputSpec;

    @Column(name = "deliverable_specs", nullable = false, columnDefinition = "TEXT")
    private String deliverableSpecs;

    @Column(name = "execution_policy", columnDefinition = "TEXT")
    private String executionPolicy;

    @Column(name = "created_by", length = 64)
    private String createdBy;

    /**
     * 产出物扣住：跑完后停在 {@code WAITING_APPROVAL}，人批了才 {@code READY}。
     *
     * <p>与 {@code taskType == "REVIEW"} 互斥 —— 两道门禁不能同时开，
     * 否则同一个产出物上会挂着两个互相打架的状态。
     */
    @Column(name = "requires_approval", nullable = false)
    private Boolean requiresApproval = Boolean.FALSE;

    /**
     * DecisionOps 用的租户 UUID（JWT {@code tenant_uuid} claim）。
     *
     * <p>{@code tenantId} 存的是 slug（如 {@code "1"}），DecisionOps 要的却是真 UUID ——
     * 从 slug 推不出来，只能在建任务时（手上还有 principal）落库。
     */
    @Column(name = "tenant_uuid", length = 64)
    private String tenantUuid;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
        if (status == null) status = TaskStatus.DRAFT.name();
        if (triggerType == null) triggerType = "MANUAL";
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
