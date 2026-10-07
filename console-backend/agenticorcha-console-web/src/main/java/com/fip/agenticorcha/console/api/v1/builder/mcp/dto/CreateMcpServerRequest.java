package com.fip.agenticorcha.console.api.v1.builder.mcp.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;
import java.util.Map;

/**
 * Phase P2-A.2 — request body for {@code POST/PUT /api/v1/mcp/servers*}.
 *
 * <p>Aligned with the gateway's {@code _McpServer} model (name/displayName/
 * description/transport/url/envConfig/tools/enabled).
 */
public record CreateMcpServerRequest(
        @NotBlank String name,
        String displayName,
        String description,
        @NotBlank String transport,
        String url,
        Map<String, Object> envConfig,
        List<Map<String, Object>> tools,
        Boolean enabled,
        String command,
        List<String> args,
        Map<String, String> env
) {
}
