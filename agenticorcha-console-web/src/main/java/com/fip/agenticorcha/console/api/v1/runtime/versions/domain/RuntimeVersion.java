package com.nxin.agenticorcha.console.api.v1.runtime.versions.domain;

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
 * Phase 6 JPA entity for the {@code runtime_versions} table (V4 migration).
 *
 * <p>Records each Agent version snapshot. Tenant-agnostic because
 * runtime version records are managed by operators (admin/owner) and shared
 * across tenants — same as the runtime_logs entity exposes an
 * {@code agentId} + {@code tenantId} pair but the versions table is
 * deliberately global.
 */
@Entity
@Table(name = "runtime_versions")
@Getter
@Setter
public class RuntimeVersion {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "agent_id", nullable = false, length = 64)
    private String agentId;

    @Column(name = "version", nullable = false, length = 64)
    private String version;

    /** "compatible" / "breaking" / "deprecated" — see PHASE6-PLAN §3.2. */
    @Column(name = "compatibility", nullable = false, length = 16)
    private String compatibility;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "released_at", nullable = false)
    private Instant releasedAt;

    @Column(name = "author", length = 64)
    private String author;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (releasedAt == null) {
            releasedAt = Instant.now();
        }
    }
}
