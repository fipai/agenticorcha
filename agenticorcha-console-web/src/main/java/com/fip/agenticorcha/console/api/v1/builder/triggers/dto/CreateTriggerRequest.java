package com.fip.agenticorcha.console.api.v1.builder.triggers.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request body for {@code POST /api/v1/triggers}.
 *
 * <p>fip's trigger is backed by {@code Notification(title, description, read,
 * time_label, icon, color)}. {@code name} → {@code title}; {@code type}/
 * {@code schedule}/{@code agentId} are flattened into {@code description}
 * (e.g., {@code "type=cron · schedule=0 9 * * * · agent=8"}). {@code read}
 * is derived from {@code enabled=true} (newly created triggers are
 * enabled by default).
 */
public record CreateTriggerRequest(
        @NotBlank String name,
        @NotBlank String type,
        String schedule,
        String agentId
) {

    public Map<String, Object> toMap() {
        StringBuilder desc = new StringBuilder();
        desc.append("type=").append(type == null ? "cron" : type);
        if (schedule != null && !schedule.isBlank()) {
            desc.append(" · schedule=").append(schedule);
        }
        if (agentId != null && !agentId.isBlank()) {
            desc.append(" · agent=").append(agentId);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", name);
        m.put("description", desc.toString());
        m.put("enabled", true);
        return m;
    }
}