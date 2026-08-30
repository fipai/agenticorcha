package com.nxin.agenticorcha.console.api.v1.builder.tools.dto;

import java.time.Instant;
import java.util.List;

/**
 * Wire contract for {@code /api/v1/tools*} — see PHASE3-PLAN §3.2.
 */
public record ToolDto(
        String id,
        String name,
        String type,
        String endpoint,
        String authType,
        String schemaRef,
        List<String> permissions,
        boolean enabled,
        Instant updatedAt
) {
}
