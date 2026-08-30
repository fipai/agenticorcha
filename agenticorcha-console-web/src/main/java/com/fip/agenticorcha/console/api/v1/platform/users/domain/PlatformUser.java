package com.nxin.agenticorcha.console.api.v1.platform.users.domain;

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
 * Phase 6 JPA entity for the {@code platform_users} table (V4 migration).
 *
 * <p>Tenant-scoped via {@code tenant_id}; uniqueness is per-tenant
 * ({@code UNIQUE(tenant_id, username)}). Roles are persisted as a
 * JSON-serialized string (TEXT) — same design point as
 * {@code ConsoleComponent.tags}.
 */
@Entity
@Table(name = "platform_users")
@Getter
@Setter
public class PlatformUser {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "username", nullable = false, length = 64)
    private String username;

    @Column(name = "email", length = 128)
    private String email;

    /** JSON-serialized array of strings, e.g. {@code ["admin","member"]}. */
    @Column(name = "roles", columnDefinition = "TEXT")
    private String roles;

    /** "active" / "disabled" / "pending" — see PHASE6-PLAN §3.3. */
    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "password_hash", length = 256)
    private String passwordHash;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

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
        if (status == null) {
            status = "active";
        }
    }
}
