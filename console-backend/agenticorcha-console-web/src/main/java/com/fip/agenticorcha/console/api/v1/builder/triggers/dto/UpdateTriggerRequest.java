package com.fip.agenticorcha.console.api.v1.builder.triggers.dto;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request body for {@code PUT /api/v1/triggers/{id}}.
 *
 * <p>所有字段可选 —— 只带要改的字段过去，fip 侧按字段名逐一覆盖，
 * 没带的保持原值。这样「只切 enabled」不用把 name/type 再抄一遍。
 */
public record UpdateTriggerRequest(
        String name,
        String type,
        String schedule,
        String agentId,
        Boolean enabled
) {

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        if (name != null && !name.isBlank()) m.put("name", name);
        if (type != null && !type.isBlank()) m.put("type", type);
        if (schedule != null) m.put("schedule", schedule);
        if (agentId != null && !agentId.isBlank()) m.put("agent_id", agentId);
        if (enabled != null) m.put("enabled", enabled);
        return m;
    }
}
