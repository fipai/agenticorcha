package com.nxin.agenticorcha.console.api.v1.builder.tools.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * Request body for {@code POST /api/v1/tools}.
 */
public record CreateToolRequest(
        @NotBlank String name,
        @NotBlank String type,
        String endpoint,
        String authType,
        String schemaRef,
        List<String> permissions,
        Boolean enabled
) {
}
