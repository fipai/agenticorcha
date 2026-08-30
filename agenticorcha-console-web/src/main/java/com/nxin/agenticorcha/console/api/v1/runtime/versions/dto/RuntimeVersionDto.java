package com.nxin.agenticorcha.console.api.v1.runtime.versions.dto;

import java.time.Instant;

/**
 * Wire contract for {@code /api/v1/runtime/versions*} — see PHASE6-PLAN §3.2.
 */
public record RuntimeVersionDto(
        String id,
        String agentId,
        String version,
        String compatibility,
        boolean active,
        Instant releasedAt,
        String author
) {
}
