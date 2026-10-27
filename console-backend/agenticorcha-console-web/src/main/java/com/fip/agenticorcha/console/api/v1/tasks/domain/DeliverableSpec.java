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
@Table(name = "deliverable_specs")
@Getter
@Setter
public class DeliverableSpec {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;
    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;
    @Column(name = "task_definition_id", nullable = false)
    private UUID taskDefinitionId;
    @Column(nullable = false, length = 32)
    private String type;
    @Column(nullable = false, length = 128)
    private String name;
    @Column(nullable = false)
    private boolean required;
    @Column(length = 64)
    private String format;
    @Column(name = "quality_rules", columnDefinition = "TEXT")
    private String qualityRules;
    @Column(columnDefinition = "TEXT")
    private String destinations;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = Instant.now();
    }
}
