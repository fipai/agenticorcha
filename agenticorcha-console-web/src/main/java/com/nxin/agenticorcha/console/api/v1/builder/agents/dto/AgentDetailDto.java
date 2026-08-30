package com.nxin.agenticorcha.console.api.v1.builder.agents.dto;

import java.time.Instant;
import java.util.List;

/**
 * Aggregated Agent detail: base agent + skill refs + version history.
 *
 * <p>{@link #versions} is currently a stub list — Phase 3+ will populate it
 * from fip version history once that endpoint is exposed.
 */
public record AgentDetailDto(
        AgentDto agent,
        List<SkillRefDto> skills,
        List<VersionHistoryDto> versions
) {

    /**
     * Single point in the Agent's version history.
     */
    public record VersionHistoryDto(
            String version,
            Instant createdAt,
            String author
    ) {
    }
}