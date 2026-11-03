package com.fip.agenticorcha.console.api.v1.builder.triggers.dto;

import java.time.Instant;

/**
 * Wire contract for {@code /api/v1/triggers*} — see PHASE4-PLAN §3.4.
 *
 * <p>{@code type} / 时间戳可空:上游没给就没有,填默认值等于编造。
 */
public record TriggerDto(
        String id,
        String name,
        String type,
        String schedule,
        String agentId,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt,
        String dataSource
) {
}