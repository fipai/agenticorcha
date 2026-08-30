package com.nxin.agenticorcha.console.api.v1.platform.permissions.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * Request body for {@code POST /api/v1/permissions/roles}.
 */
public record CreateRoleRequest(
        @NotBlank String name,
        String tenantId,
        List<String> permissionIds
) {
}
