package com.nxin.agenticorcha.console.api.v1.platform.permissions.domain;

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
 * Phase 6 JPA entity for the {@code platform_roles} table (V4 migration).
 *
 * <p>Defines tenant-scoped role bundles. Permissions are persisted as a
 * JSON-serialized array of permission ids (TEXT) — same design point as
 * {@code ConsoleComponent.tags} / {@code PlatformUser.roles}. The
 * {@code platform_permissions} catalog is hardcoded in
 * {@code PermissionService.PERMISSION_CATALOG} and does not need a table.
 */
@Entity
@Table(name = "platform_roles")
@Getter
@Setter
public class PlatformRole {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", length = 64)
    private String tenantId;

    @Column(name = "name", nullable = false, length = 64)
    private String name;

    /** JSON-serialized array of permission ids, e.g. {@code ["agent.read","agent.write"]}. */
    @Column(name = "permissions", columnDefinition = "TEXT")
    private String permissions;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
