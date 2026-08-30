package com.nxin.agenticorcha.console.api.v1.platform.tenants.domain;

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
 * Phase 6 JPA entity for the {@code platform_tenants} table (V4 migration).
 *
 * <p>Tenant records are global (cross-tenant by design — they describe
 * tenants). Soft-delete via {@code deleted} + {@code deleted_at}; the
 * service layer hides deleted tenants from list/get responses.
 */
@Entity
@Table(name = "platform_tenants")
@Getter
@Setter
public class PlatformTenant {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = 128)
    private String name;

    @Column(name = "subscription_tier", length = 32)
    private String subscriptionTier;

    @Column(name = "agent_limit", nullable = false)
    private int agentLimit;

    @Column(name = "token_quota", nullable = false)
    private long tokenQuotaPerMonth;

    @Column(name = "token_used", nullable = false)
    private long tokenUsed;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "deleted_at")
    private Instant deletedAt;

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
        if (subscriptionTier == null) {
            subscriptionTier = "free";
        }
        if (tokenQuotaPerMonth <= 0) {
            tokenQuotaPerMonth = 1_000_000L;
        }
    }
}
