package com.nxin.agenticorcha.console.api.v1.platform.audit.service;

import java.time.Instant;

/**
 * Internal record carrying the multi-dimensional filter for the audit
 * log list endpoint. Decouples the {@link AuditService} signature from
 * the controller parameter list.
 *
 * <p>All fields are optional. {@code from} / {@code to} default to
 * "last 7 days"; the rest are null-only filters.
 */
public record AuditQuery(
        Instant from,
        Instant to,
        String actorId,
        String action,
        String resource,
        String tenantId,
        Integer page,
        Integer pageSize
) {
}
