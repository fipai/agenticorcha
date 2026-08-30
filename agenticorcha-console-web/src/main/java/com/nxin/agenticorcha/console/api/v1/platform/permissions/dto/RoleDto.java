package com.nxin.agenticorcha.console.api.v1.platform.permissions.dto;

import java.time.Instant;
import java.util.List;

/**
 * Wire contract for a role bundle — see PHASE6-PLAN §3.5.
 */
public record RoleDto(
        String id,
        String name,
        String tenantId,
        List<PermissionDto> permissions,
        Instant createdAt
) {
}
