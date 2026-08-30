package com.nxin.agenticorcha.console.api.v1.platform.permissions.dto;

/**
 * Wire contract for a single permission entry — see PHASE6-PLAN §3.5.
 *
 * <p>Permissions form a static catalog managed in
 * {@code PermissionService.PERMISSION_CATALOG} (no PG table needed — the
 * set of (resource, action) pairs is fixed at compile time).
 */
public record PermissionDto(
        String id,
        String resource,
        String action,
        String description
) {
}
