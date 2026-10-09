package com.fip.agenticorcha.console.api.v1.tasks.dto;

import java.util.List;

public record TaskRunDetailDto(
        TaskRunDto run,
        List<TaskStepRunDto> steps,
        List<BusinessDeliverableDto> deliverables) {
}
