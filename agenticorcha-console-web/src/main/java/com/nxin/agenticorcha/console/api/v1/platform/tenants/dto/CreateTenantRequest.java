package com.nxin.agenticorcha.console.api.v1.platform.tenants.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for {@code POST /api/v1/tenants} and {@code PUT /api/v1/tenants/{id}}.
 */
public record CreateTenantRequest(
        @NotBlank String name,
        String subscriptionTier,
        Long agentLimit,
        Long tokenQuotaPerMonth
) {
}
