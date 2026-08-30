package com.fip.agenticorcha.console.api.v1.runtime.logs.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Phase 5 JPA entity for the {@code runtime_logs} table.
 *
 * <p>Used by the {@code /api/v1/runtime/logs*} surface. Tenant-scoped reads
 * via {@code findByTenantId...} so a single tenant can never see another's
 * entries. {@code context} is stored as a JSON-serialized TEXT string (no
 * JSONB in this migration — Phase 4 §6.2 design point).
 */
@Entity
@Table(name = "runtime_logs")
@Getter
@Setter
public class RuntimeLog {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "timestamp", nullable = false)
    private Instant timestamp;

    @Column(name = "level", nullable = false, length = 16)
    private String level;

    @Column(name = "agent_id", length = 64)
    private String agentId;

    @Column(name = "skill_id", length = 64)
    private String skillId;

    @Column(name = "message", columnDefinition = "TEXT")
    private String message;

    @Column(name = "stack_trace", columnDefinition = "TEXT")
    private String stackTrace;

    /** JSON-serialized key/value bag, e.g. {@code {"requestId":"r-1"}}. */
    @Column(name = "context", columnDefinition = "TEXT")
    private String context;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }
}