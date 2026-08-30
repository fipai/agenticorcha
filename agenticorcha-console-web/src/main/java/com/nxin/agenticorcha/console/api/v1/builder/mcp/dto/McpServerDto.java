package com.nxin.agenticorcha.console.api.v1.builder.mcp.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Wire contract for {@code /api/v1/mcp/servers*} — see PHASE3-PLAN §3.3.
 */
public record McpServerDto(
        String id,
        String name,
        String transport,
        String command,
        List<String> args,
        Map<String, String> env,
        String status,
        Instant updatedAt
) {
}
