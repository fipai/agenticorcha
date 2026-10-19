package com.fip.agenticorcha.console.api.v1.tasks.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.Map;

public record SubmitDecisionRequest(
        @NotNull UUID caseId,
        @NotNull @DecimalMin("0.00") BigDecimal totalBudget,
        @NotNull @DecimalMin("0.00") BigDecimal totalAllocated,
        String summary,
        Map<String, Object> effect) {
}
