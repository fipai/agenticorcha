package com.fip.agenticorcha.console.api.v1.tasks.dto;

import jakarta.validation.constraints.NotBlank;

public record DeliverableSpecRequest(
        @NotBlank String type,
        @NotBlank String name,
        boolean required,
        String format,
        String qualityRules,
        String destinations) {
}
