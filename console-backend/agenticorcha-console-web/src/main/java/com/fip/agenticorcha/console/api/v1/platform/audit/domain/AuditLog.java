package com.fip.agenticorcha.console.api.v1.platform.audit.domain;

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
 * Phase 6 JPA entity for the {@code audit_logs} table (V4 migration).
 *
 * <p>Cross-tenant by design — audit log reads are admin/owner only and
 * are not constrained by the current JWT's {@code tenant_id}. The service
 * layer still exposes {@code tenantId} as an optional filter so admins can
 * drill into a specific tenant.
 */
@Entity
@Table(name = "audit_logs")
@Getter
@Setter
public class AuditLog {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "timestamp", nullable = false)
    private Instant timestamp;

    @Column(name = "actor_id", nullable = false, length = 64)
    private String actorId;

    @Column(name = "actor_name", length = 128)
    private String actorName;

    @Column(name = "action", nullable = false, length = 64)
    private String action;

    /** {@code success} / {@code failure} — null for rows written before V11. */
    @Column(name = "outcome", length = 16)
    private String outcome;

    @Column(name = "resource", length = 64)
    private String resource;

    @Column(name = "resource_id", length = 64)
    private String resourceId;

    @Column(name = "tenant_id", length = 64)
    private String tenantId;

    /**
     * Cross-product tenant key — the {@code tenant_uuid} JWT claim.
     *
     * <p>{@code tenantId} holds the slug (e.g. {@code "1"}), which means
     * nothing outside this database. Cross-product audit aggregation needs
     * the same identifier every other product uses.
     */
    @Column(name = "tenant_uuid", length = 64)
    private String tenantUuid;

    /** JSON-serialized snapshot of the resource before the action. */
    @Column(name = "before_state", columnDefinition = "TEXT")
    private String beforeState;

    /** JSON-serialized snapshot of the resource after the action. */
    @Column(name = "after_state", columnDefinition = "TEXT")
    private String afterState;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "user_agent", length = 256)
    private String userAgent;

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
