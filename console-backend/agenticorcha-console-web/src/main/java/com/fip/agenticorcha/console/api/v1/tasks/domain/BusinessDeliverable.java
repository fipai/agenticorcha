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
@Table(name = "business_deliverables")
@Getter
@Setter
public class BusinessDeliverable {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;
    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;
    @Column(name = "task_run_id", nullable = false)
    private UUID taskRunId;
    @Column(name = "spec_id")
    private UUID specId;
    @Column(nullable = false, length = 32)
    private String type;
    @Column(nullable = false, length = 128)
    private String name;
    @Column(length = 64)
    private String version;
    @Column(nullable = false, length = 32)
    private String status;
    @Column(name = "quality_status", length = 32)
    private String qualityStatus;
    @Column(name = "artifact_id", length = 128)
    private String artifactId;
    @Column(name = "resource_uri", columnDefinition = "TEXT")
    private String resourceUri;
    @Column(columnDefinition = "TEXT")
    private String metadata;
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
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
