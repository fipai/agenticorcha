package com.fip.agenticorcha.console.api.v1.tasks.dto;

import java.util.UUID;

public record BusinessDeliverableContentDto(
        UUID id,
        String type,
        String name,
        String status,
        String content,
        String history,
        String resourceUri) {
}
