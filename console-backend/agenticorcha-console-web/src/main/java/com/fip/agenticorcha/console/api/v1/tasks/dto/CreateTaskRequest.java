package com.fip.agenticorcha.console.api.v1.tasks.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record CreateTaskRequest(
        @NotBlank String name,
        @NotBlank String goal,
        @NotBlank String taskType,
        @NotBlank String agentId,
        String triggerType,
        String triggerSpec,
        String inputSpec,
        String executionPolicy,
        @NotEmpty List<@Valid DeliverableSpecRequest> deliverableSpecs,
        /** 产出物扣住：跑完后停在「待审批」，人批了才生效。与 taskType=REVIEW 互斥。 */
        boolean requiresApproval) {

    /** 兼容旧调用方（不带审批门禁）。 */
    public CreateTaskRequest(String name, String goal, String taskType, String agentId,
                             String triggerType, String triggerSpec, String inputSpec,
                             String executionPolicy, List<DeliverableSpecRequest> deliverableSpecs) {
        this(name, goal, taskType, agentId, triggerType, triggerSpec, inputSpec,
                executionPolicy, deliverableSpecs, false);
    }
}
