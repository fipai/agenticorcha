package com.nxin.agenticorcha.console.api.v1.builder.skills.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for {@code POST /api/v1/skills}. Field names mirror the fip
 * payload so the service can forward without further renaming.
 */
public record CreateSkillRequest(
        @NotBlank String name,
        @NotBlank String type,
        String displayName,
        String description,
        String version,
        String author
) {
}
