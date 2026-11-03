package com.fip.agenticorcha.console.api.v1.builder.triggers.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request body for {@code POST /api/v1/triggers}.
 *
 * <p>fip 的触发器落在真正的 {@code triggers} 表上（列：name / type / schedule /
 * agent_id / enabled）。这里按同一份契约映射，不再往 Notification 的
 * title/description 里塞。
 */
public record CreateTriggerRequest(
        @NotBlank String name,
        String type,
        String schedule,
        String agentId
) {

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        if (type != null && !type.isBlank()) m.put("type", type);
        if (schedule != null) m.put("schedule", schedule);
        if (agentId != null && !agentId.isBlank()) m.put("agent_id", agentId);
        m.put("enabled", true);
        return m;
    }
}
