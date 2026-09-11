package com.fip.agenticorcha.console.api.v1.builder.skills.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request body for {@code POST /api/v1/skills}.
 *
 * <p>Forwarded fields: {@code name}, {@code name_cn} (= {@code displayName}),
 * {@code description}. {@code type}, {@code version}, {@code author} are
 * acknowledged in the wire contract but not persisted by fip's current
 * {@code Skill} ORM (they round-trip via {@code _serialize_skill}
 * placeholders).
 */
public record CreateSkillRequest(
        @NotBlank String name,
        @NotBlank String type,
        String displayName,
        String description,
        String version,
        String author
) {

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("name_cn", (displayName == null || displayName.isBlank()) ? name : displayName);
        m.put("description", description == null ? "" : description);
        return m;
    }
}
