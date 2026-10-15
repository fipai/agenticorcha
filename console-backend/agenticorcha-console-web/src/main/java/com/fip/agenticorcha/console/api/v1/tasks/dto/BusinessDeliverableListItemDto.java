package com.fip.agenticorcha.console.api.v1.tasks.dto;

import java.util.UUID;

public record BusinessDeliverableListItemDto(
        UUID id,
        UUID taskId,
        String name,
        String type,
        String status,
        String taskName,
        String resourceUri
) {}
