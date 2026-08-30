package com.nxin.agenticorcha.console.api.v1.builder.agents.dto;

import java.time.Instant;

/**
 * Normalized Agent record returned to the AgenticOrchaConsole frontend.
 *
 * <p>Field names are stable wire contracts — do not rename without updating
 * the frontend {@code api/types/index.ts} and the OpenAPI snapshot.
 */
public record AgentDto(
        String id,
        String name,
        String description,
        OwnerType ownerType,
        String ownerId,
        Integer versionType,
        String identity,
        AgentStatus status,
        Instant updatedAt
) {
}