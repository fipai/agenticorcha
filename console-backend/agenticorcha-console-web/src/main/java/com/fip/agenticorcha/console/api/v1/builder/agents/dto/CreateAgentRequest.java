package com.fip.agenticorcha.console.api.v1.builder.agents.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request body for {@code POST /api/v1/agents}.
 *
 * <p>Only {@code name} and {@code description} are forwarded to fip's
 * write endpoint — the underlying {@code Agent} ORM does not yet carry
 * {@code ownerType}, {@code identity}, {@code ownerId} (those remain
 * tenant-level placeholders on the read side). The service discards
 * them when forwarding; GET responses still expose the placeholders
 * via {@code _serialize_agent}.
 */
public record CreateAgentRequest(
        @NotBlank @Size(max = 64) String name,
        @Size(max = 512) String description,
        OwnerType ownerType,
        @Size(max = 64) String identity,
        @Size(max = 64) String ownerId
) {
    public CreateAgentRequest {
        if (description == null) {
            description = "";
        }
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("description", description);
        return m;
    }
}
