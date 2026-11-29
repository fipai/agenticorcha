package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStatus;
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
        // 审批门禁任务的决策由系统自动提交 —— 人工再提一份就是两条决策，
        // 人批的那条和系统交的那条对不上。
        // 等审批时（WAITING_APPROVAL）拦一道；批完之后（run 已 SUCCEEDED 但带着
        // approvalDecisionId）再拦一道 —— 只看状态的话，批完那一小段是漏的。
        if (TaskStatus.WAITING_APPROVAL.name().equals(detail.run().status())
                || detail.run().approvalDecisionId() != null) {
            // 这条文案要直接回给人看 —— 用户要知道下一步是「去审批中心」，
            // 而不是只看到一句 Resource conflict。
            throw BizException.userFacing(ErrorCode.RESOURCE_CONFLICT,
                    "该任务启用了审批门禁，决策由系统自动提交，请到审批中心处理");
        }
        if (!List.of("SUCCEEDED", "PARTIAL_SUCCESS").contains(detail.run().status())) {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT, "only successful task runs can become decisions");
        }
        if (detail.deliverables() == null || detail.deliverables().isEmpty()) {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT, "task run has no business deliverables");
        }
        List<Map<String, Object>> options = buildOptions(detail.deliverables());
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

    /**
     * 产出物 → 决策选项。
     *
     * <p>人工提交与审批门禁作业共用这一份构造 —— 两边看到的必须是同一批产出物，
     * 否则「人批的那条」和「系统自动提交的那条」内容对不上。
     */
    public List<Map<String, Object>> buildOptions(List<BusinessDeliverableDto> deliverables) {
        return deliverables.stream().map(this::toOption).toList();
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
