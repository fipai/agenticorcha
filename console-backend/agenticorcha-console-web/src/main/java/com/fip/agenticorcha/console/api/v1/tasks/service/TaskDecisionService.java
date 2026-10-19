package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.SubmitDecisionRequest;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskRunDetailDto;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.DecisionOpsClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TaskDecisionService {
    private final TaskService taskService;
    private final DecisionOpsClient decisionOpsClient;

    public Map<String, Object> submit(UserPrincipal principal, UUID taskId, UUID runId,
                                      SubmitDecisionRequest request, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "Idempotency-Key is required");
        }
        TaskRunDetailDto detail = taskService.runDetail(principal, taskId, runId);
        if (!List.of("SUCCEEDED", "PARTIAL_SUCCESS").contains(detail.run().status())) {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT, "only successful task runs can become decisions");
        }
        if (detail.deliverables() == null || detail.deliverables().isEmpty()) {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT, "task run has no business deliverables");
        }
        List<Map<String, Object>> options = detail.deliverables().stream()
                .map(this::toOption)
                .toList();
        Map<String, Object> decisionJson = new LinkedHashMap<>();
        decisionJson.put("options", options);
        decisionJson.put("source", "AGENTICORCHA");
        decisionJson.put("task_run_id", runId);
        if (request.effect() != null && !request.effect().isEmpty()) {
            decisionJson.put("effects", List.of(request.effect()));
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("decisionDate", LocalDate.now());
        body.put("totalBudget", request.totalBudget());
        body.put("totalAllocated", request.totalAllocated());
        body.put("summary", request.summary());
        body.put("decisionJson", decisionJson);
        return decisionOpsClient.createDecision(principal, request.caseId(), idempotencyKey.trim(), body);
    }

    private Map<String, Object> toOption(BusinessDeliverableDto deliverable) {
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("deliverable_id", deliverable.id());
        option.put("type", deliverable.type());
        option.put("name", deliverable.name());
        option.put("version", deliverable.version());
        option.put("status", deliverable.status());
        option.put("quality_status", deliverable.qualityStatus());
        option.put("artifact_id", deliverable.artifactId());
        option.put("resource_uri", deliverable.resourceUri());
        return option;
    }
}
