package com.nxin.agenticorcha.console.api.v1.builder.triggers.dto;

import java.time.Instant;

/**
 * Wire contract for {@code /api/v1/triggers*} — see PHASE4-PLAN §3.4.
 */
public record TriggerDto(
        String id,
        String name,
        String type,
        String schedule,
        String agentId,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt
) {
}