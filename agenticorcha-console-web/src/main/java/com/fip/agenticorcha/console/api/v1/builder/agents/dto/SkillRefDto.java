package com.nxin.agenticorcha.console.api.v1.builder.agents.dto;

/**
 * Lightweight skill reference embedded in {@link AgentDetailDto}.
 * Maps to fip {@code general_skills_info[]} entries.
 */
public record SkillRefDto(
        String name,
        String type,
        String displayName,
        String description,
        String version
) {
}