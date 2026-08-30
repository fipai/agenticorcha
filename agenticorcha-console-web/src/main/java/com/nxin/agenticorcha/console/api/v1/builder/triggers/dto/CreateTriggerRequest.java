package com.nxin.agenticorcha.console.api.v1.builder.triggers.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for {@code POST /api/v1/triggers}.
 */
public record CreateTriggerRequest(
        @NotBlank String name,
        @NotBlank String type,
        String schedule,
        String agentId
) {
}