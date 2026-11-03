package com.fip.agenticorcha.console.api.v1.builder.skills.dto;

import java.time.Instant;
import java.util.List;

/**
 * Normalized Skill record returned to the AgenticOrchaConsole frontend.
 *
 * <p>Wire contract for {@code /api/v1/skills*} — see PHASE3-PLAN §3.1.
 *
 * <p>{@code agentIds} is the list of agent ids the skill is bound to (Phase
 * P0-A). The frontend uses it to render an "available to" hint; the backend's
 * {@code AgentService.filterSkillsForAgent} uses it to detect shared bindings.
 * When the gateway returns only the legacy {@code agent_id} string, the list
 * collapses to a single element so the wire contract remains backward
 * compatible with older snapshots.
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
        Instant updatedAt,
        List<String> agentIds,
        String dataSource
) {
}
