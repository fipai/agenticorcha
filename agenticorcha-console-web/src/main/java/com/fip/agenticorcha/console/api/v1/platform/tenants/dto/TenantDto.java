package com.nxin.agenticorcha.console.api.v1.platform.tenants.dto;

import java.time.Instant;

/**
 * Wire contract for {@code /api/v1/tenants*} — see PHASE6-PLAN §3.4.
 */
public record TenantDto(
        String id,
        String name,
        String subscriptionTier,
        long agentLimit,
        long tokenQuotaPerMonth,
        long tokenUsed,
        boolean deleted,
        Instant createdAt
) {
}
