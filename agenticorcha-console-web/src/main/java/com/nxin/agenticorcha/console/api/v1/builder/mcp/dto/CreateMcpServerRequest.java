package com.nxin.agenticorcha.console.api.v1.builder.mcp.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;
import java.util.Map;

/**
 * Request body for {@code POST /api/v1/mcp/servers}.
 */
public record CreateMcpServerRequest(
        @NotBlank String name,
        @NotBlank String transport,
        String command,
        List<String> args,
        Map<String, String> env
) {
}
