package com.fip.agenticorcha.console.api.v1.builder.agents.dto;

import java.util.List;

/**
 * Lightweight skill reference embedded in {@link AgentDetailDto}.
 * Maps to fip {@code general_skills_info[]} entries.
 *
 * <p>Phase P1-A — <code>agentIds</code> + <code>sharedCount</code> enable the
 * shared-skill badge in the Agent detail UI. When <code>sharedCount > 1</code>
 * the skill is bound to multiple agents; the current agent is one of them
 * (always included in <code>agentIds</code>). Legacy payloads without
 * <code>agentIds</code> will report <code>sharedCount = 1</code> (treated as
 * single-binding, no shared badge).
 */
public record SkillRefDto(
        String name,
        String type,
        String displayName,
        String description,
        String version,
        List<String> agentIds,
        int sharedCount
) {
}