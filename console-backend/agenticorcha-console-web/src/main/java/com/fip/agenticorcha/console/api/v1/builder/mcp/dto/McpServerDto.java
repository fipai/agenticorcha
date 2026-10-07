package com.fip.agenticorcha.console.api.v1.builder.mcp.dto;

import java.util.List;
import java.util.Map;

/**
 * Phase P2-A.2 wire contract for {@code /api/v1/mcp/servers*} — matches the
 * gateway's {@code _serialize_mcp()} output (gateway/unified_main.py line
 * 1179). Replaces the Phase-3 stdio shape ({@code command/args/env}) with the
 * gateway's sse/streamable shape ({@code url/envConfig/tools}).
 *
 * <p>Legacy fields ({@code command/args/env}) are kept as nullable convenience
 * accessors for backward compatibility.
 */
public record McpServerDto(
        String id,
        String name,
        String displayName,
        String description,
        String transport,
        String url,
        Map<String, Object> envConfig,
        List<Map<String, Object>> tools,
        boolean enabled,
        String status,
        String lastCheckAt,
        String lastError,
        String createdAt,
        String updatedAt,
        String command,
        List<String> args,
        Map<String, String> env
) {
}
