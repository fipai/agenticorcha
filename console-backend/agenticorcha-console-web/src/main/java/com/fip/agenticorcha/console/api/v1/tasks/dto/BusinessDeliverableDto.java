package com.fip.agenticorcha.console.api.v1.tasks.dto;

import java.util.UUID;

public record BusinessDeliverableDto(
        UUID id,
        String type,
        String name,
        String version,
        String status,
        String qualityStatus,
        String artifactId,
        String resourceUri) {
}
