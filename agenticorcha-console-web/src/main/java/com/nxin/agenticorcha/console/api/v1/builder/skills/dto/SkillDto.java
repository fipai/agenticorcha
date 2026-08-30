package com.nxin.agenticorcha.console.api.v1.builder.skills.dto;

import java.time.Instant;

/**
 * Normalized Skill record returned to the AgenticOrchaConsole frontend.
 *
 * <p>Wire contract for {@code /api/v1/skills*} — see PHASE3-PLAN §3.1.
 */
public record SkillDto(
        String id,
        String name,
        String type,
        String displayName,
        String description,
        String version,
        String author,
        int bindingCount,
        Instant createdAt,
        Instant updatedAt
) {
}
