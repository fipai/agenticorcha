package com.fip.agenticorcha.console.api.v1.platform.audit.dto;

import java.time.Instant;
import java.util.Map;

/**
 * Wire contract for {@code /api/v1/audit/logs*} — see PHASE6-PLAN §3.6.
 *
 * <p>{@code before} and {@code after} are free-form key/value bags holding
 * the resource snapshot at the time of the action.
 */
public record AuditLogDto(
        String id,
        Instant timestamp,
        String actorId,
        String actorName,
        String action,
        String outcome,
        String resource,
        String resourceId,
        String tenantId,
        String tenantUuid,
        Map<String, Object> before,
        Map<String, Object> after,
        String ipAddress,
        String userAgent
) {
}
