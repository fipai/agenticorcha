package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.DeliverableSpec;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStepRun;
import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableContentDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableListItemDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.CreateTaskRequest;
import com.fip.agenticorcha.console.api.v1.tasks.dto.DeliverableSpecRequest;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskRunDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskRunDetailDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskStepRunDto;
import com.fip.agenticorcha.console.api.v1.tasks.repo.BusinessDeliverableRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.DeliverableSpecRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskDefinitionRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskStepRunRepository;
import com.fip.agenticorcha.console.integration.fip.DecisionOpsClient;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.chatbot.schedule.dto.ScheduleTaskCreateRequest;
import com.fip.chatbot.schedule.service.ScheduleTaskService;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TaskService {
    private final TaskDefinitionRepository taskRepository;
    private final TaskRunRepository runRepository;
    private final TaskStepRunRepository stepRunRepository;
    private final DeliverableSpecRepository deliverableSpecRepository;
    private final BusinessDeliverableRepository deliverableRepository;
    private final TaskExecutionPort executionPort;
    private final DecisionOpsClient decisionOpsClient;
    private final ObjectMapper objectMapper;
    @Autowired(required = false)
    private ScheduleTaskService scheduleTaskService;

    public PageResponse<TaskDto> list(UserPrincipal principal, PageRequest pageRequest) {
        String tenantId = tenant(principal);
        var page = taskRepository.findByTenantIdOrderByUpdatedAtDesc(tenantId,
                org.springframework.data.domain.PageRequest.of(pageRequest.page() - 1, pageRequest.pageSize()));
        return PageResponse.of(page.map(this::toDto));
    }

    public TaskDto get(UserPrincipal principal, UUID id) {
        TaskDefinition task = find(principal, id);
        return toDto(task);
    }

    @Transactional
    public TaskDto create(UserPrincipal principal, CreateTaskRequest request) {
        String tenantId = tenant(principal);
        TaskDefinition task = new TaskDefinition();
        task.setTenantId(tenantId);
        task.setName(request.name());
        task.setGoal(request.goal());
        task.setTaskType(request.taskType().toUpperCase());
        task.setTriggerType(request.triggerType() == null ? "MANUAL" : request.triggerType().toUpperCase());
        task.setTriggerSpec(request.triggerSpec());
        task.setAgentId(request.agentId());
        task.setInputSpec(request.inputSpec());
        task.setExecutionPolicy(request.executionPolicy());
        task.setCreatedBy(principal.userId());
        task.setDeliverableSpecs(writeJson(request.deliverableSpecs()));
        TaskDefinition saved = taskRepository.save(task);
        bindScheduleIfNeeded(saved, request, tenantId);
        for (DeliverableSpecRequest requestSpec : request.deliverableSpecs()) {
            DeliverableSpec spec = new DeliverableSpec();
            spec.setTenantId(tenantId);
            spec.setTaskDefinitionId(saved.getId());
            spec.setType(requestSpec.type().toUpperCase());
            spec.setName(requestSpec.name());
            spec.setRequired(requestSpec.required());
            spec.setFormat(requestSpec.format());
            spec.setQualityRules(requestSpec.qualityRules());
            spec.setDestinations(requestSpec.destinations());
            deliverableSpecRepository.save(spec);
        }
        return toDto(saved);
    }

    @Transactional
    public TaskRunDto run(UserPrincipal principal, UUID taskId) {
        TaskDefinition task = find(principal, taskId);
        String tenantId = tenant(principal);
        return startRun(task, tenantId, "MANUAL", null);
    }

    /**
     * Start an AgenticOrcha task only after DecisionOps accepts the iteration's
     * approved execution transition. The same key protects both the remote
     * transition and the local TaskRun from retry duplication.
     */
    @Transactional
    public TaskRunDto runApprovedIteration(UserPrincipal principal, UUID caseId, UUID iterationId,
                                           CreateTaskRequest request, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "Idempotency-Key is required");
        }
        String tenantId = tenant(principal);
        TaskRun existing = runRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey.trim())
                .orElse(null);
        if (existing != null) return toDto(existing);
        TaskDto task = create(principal, request);
        decisionOpsClient.transitionIteration(
                principal, caseId, iterationId, "START_EXECUTION", idempotencyKey.trim());
        TaskDefinition definition = find(principal, task.id());
        return startRun(definition, tenantId, "RSI_ITERATION:" + iterationId, idempotencyKey.trim());
    }

    @Transactional
    public TaskRunDto triggerWebhook(UserPrincipal principal, UUID taskId, String idempotencyKey) {
        TaskDefinition task = find(principal, taskId);
        if (!"WEBHOOK".equals(task.getTriggerType())) {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT, "task is not configured for WEBHOOK trigger");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "Idempotency-Key is required");
        }
        return startRun(task, tenant(principal), "WEBHOOK", idempotencyKey.trim());
    }

    public List<TaskRunDto> runs(UserPrincipal principal, UUID taskId) {
        String tenantId = tenant(principal);
        find(principal, taskId);
        return runRepository.findByTenantIdAndTaskDefinitionIdOrderByCreatedAtDesc(tenantId, taskId)
                .stream().map(this::toDto).toList();
    }

    public TaskRunDetailDto runDetail(UserPrincipal principal, UUID taskId, UUID runId) {
        String tenantId = tenant(principal);
        find(principal, taskId);
        TaskRun run = runRepository.findByTenantIdAndId(tenantId, runId)
                .filter(item -> taskId.equals(item.getTaskDefinitionId()))
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND, "run not found: " + runId));
        List<TaskStepRunDto> steps = stepRunRepository.findByTenantIdAndTaskRunIdOrderByStepIndexAsc(tenantId, runId)
                .stream().map(this::toDto).toList();
        List<BusinessDeliverableDto> deliverables = deliverableRepository
                .findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(tenantId, runId)
                .stream().map(this::toDto).toList();
        return new TaskRunDetailDto(toDto(run), steps, deliverables);
    }

    public BusinessDeliverableContentDto getConversationContent(UserPrincipal principal, String conversationId) {
        String tenantId = tenant(principal);
        if (conversationId == null || conversationId.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "conversation id is required");
        }
        String resourceUri = "/api/v1/tasks/runs/conversations/" + conversationId;
        var deliverable = deliverableRepository.findFirstByTenantIdAndResourceUri(tenantId, resourceUri)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND, "conversation result not found"));
        JsonNode metadata = readJson(deliverable.getMetadata());
        return new BusinessDeliverableContentDto(
                deliverable.getId(), deliverable.getType(), deliverable.getName(), deliverable.getStatus(),
                text(metadata, "reply"), text(metadata, "history"), deliverable.getResourceUri());
    }

    public PageResponse<BusinessDeliverableListItemDto> listDeliverables(
            UserPrincipal principal, PageRequest pageRequest, UUID taskId,
            String type, String status, String keyword) {
        String tenantId = tenant(principal);
        var page = deliverableRepository.search(tenantId, taskId, normalize(type), normalize(status), normalize(keyword),
                org.springframework.data.domain.PageRequest.of(pageRequest.page() - 1, pageRequest.pageSize()));
        return PageResponse.of(page);
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase();
    }

    @Transactional
    public TaskRunDto retry(UserPrincipal principal, UUID taskId, UUID runId) {
        String tenantId = tenant(principal);
        TaskDefinition task = find(principal, taskId);
        TaskRun previous = runRepository.findByTenantIdAndId(tenantId, runId)
                .filter(item -> taskId.equals(item.getTaskDefinitionId()))
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND, "run not found: " + runId));
        if (!List.of("FAILED", "PARTIAL_SUCCESS", "TIMED_OUT").contains(previous.getStatus())) {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT, "only failed runs can be retried");
        }
        return startRun(task, tenantId, "RETRY:" + runId, null);
    }

    @Transactional
    public TaskRunDto cancel(UserPrincipal principal, UUID taskId, UUID runId) {
        String tenantId = tenant(principal);
        find(principal, taskId);
        TaskRun run = runRepository.findByTenantIdAndId(tenantId, runId)
                .filter(item -> taskId.equals(item.getTaskDefinitionId()))
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND, "run not found: " + runId));
        if (!"PENDING".equals(run.getStatus())) {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT, "only pending runs can be canceled safely");
        }
        run.setStatus("CANCELED");
        run.setCompletedAt(Instant.now());
        return toDto(runRepository.save(run));
    }

    @Transactional
    public TaskRunDto approveReview(UserPrincipal principal, UUID taskId, UUID runId) {
        return decideReview(principal, taskId, runId, true, null);
    }

    @Transactional
    public TaskRunDto rejectReview(UserPrincipal principal, UUID taskId, UUID runId, String reason) {
        return decideReview(principal, taskId, runId, false, reason);
    }

    private TaskRunDto decideReview(UserPrincipal principal, UUID taskId, UUID runId,
                                    boolean approved, String reason) {
        String tenantId = tenant(principal);
        TaskDefinition task = find(principal, taskId);
        if (!"REVIEW".equalsIgnoreCase(task.getTaskType())) {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT, "only REVIEW tasks require a review decision");
        }
        TaskRun run = runRepository.findByTenantIdAndId(tenantId, runId)
                .filter(item -> taskId.equals(item.getTaskDefinitionId()))
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND, "run not found: " + runId));
        if (!"WAITING_REVIEW".equals(run.getStatus())) {
            throw new BizException(ErrorCode.RESOURCE_CONFLICT, "run is not waiting for review");
        }
        Instant now = Instant.now();
        run.setStatus(approved ? "SUCCEEDED" : "FAILED");
        run.setCompletedAt(now);
        run.setReviewedBy(principal.userId());
        run.setReviewedAt(now);
        run.setReviewReason(approved ? null : (reason == null || reason.isBlank() ? "review rejected" : reason.trim()));
        run.setErrorCode(approved ? null : "REVIEW_REJECTED");
        run.setErrorMessage(approved ? null : (reason == null || reason.isBlank() ? "review rejected" : reason.trim()));
        stepRunRepository.findByTenantIdAndTaskRunIdOrderByStepIndexAsc(tenantId, runId).forEach(step -> {
            step.setStatus(approved ? "SUCCEEDED" : "REJECTED");
            step.setCompletedAt(now);
            if (!approved) step.setErrorCode("REVIEW_REJECTED");
            stepRunRepository.save(step);
        });
        deliverableRepository.findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(tenantId, runId).forEach(deliverable -> {
            if ("PENDING_REVIEW".equals(deliverable.getStatus())) {
                deliverable.setStatus(approved ? "READY" : "REJECTED");
                deliverable.setQualityStatus(approved ? "VERIFIED" : "REJECTED");
                deliverableRepository.save(deliverable);
            }
        });
        return toDto(runRepository.save(run));
    }

    private TaskRunDto startRun(TaskDefinition task, String tenantId, String triggerSource, String idempotencyKey) {
        if (idempotencyKey != null) {
            TaskRun existing = runRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (existing != null) return toDto(existing);
        }
        TaskRun run = new TaskRun();
        run.setTenantId(tenantId); run.setTaskDefinitionId(task.getId());
        run.setTriggerSource(triggerSource);
        run.setIdempotencyKey(idempotencyKey == null
                ? tenantId + ":" + task.getId() + ":" + triggerSource + ":" + UUID.randomUUID()
                : idempotencyKey);
        run.setStartedAt(Instant.now()); run = runRepository.save(run);
        TaskExecutionPort.ExecutionResult result = executionPort.execute(task, run.getId());
        run.setStatus(result.status()); run.setErrorCode(result.errorCode()); run.setErrorMessage(result.errorMessage());
        if ("FAILED".equals(result.status())) run.setCompletedAt(Instant.now());
        return toDto(runRepository.save(run));
    }

    private TaskDefinition find(UserPrincipal principal, UUID id) {
        return taskRepository.findByTenantIdAndId(tenant(principal), id)
                .orElseThrow(() -> new BizException(ErrorCode.RESOURCE_NOT_FOUND, "task not found: " + id));
    }

    private String tenant(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null || principal.tenantId().isBlank()) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        return principal.tenantId();
    }

    private TaskDto toDto(TaskDefinition task) {
        List<TaskRunDto> runs = runRepository.findByTenantIdAndTaskDefinitionIdOrderByCreatedAtDesc(task.getTenantId(), task.getId())
                .stream().limit(5).map(this::toDto).toList();
        List<BusinessDeliverableDto> deliverables = runs.stream()
                .flatMap(run -> deliverableRepository.findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(task.getTenantId(), run.id()).stream())
                .map(d -> new BusinessDeliverableDto(d.getId(), d.getType(), d.getName(), d.getVersion(), d.getStatus(), d.getQualityStatus(), d.getArtifactId(), d.getResourceUri()))
                .toList();
        return new TaskDto(task.getId(), task.getName(), task.getGoal(), task.getTaskType(), task.getTriggerType(),
                task.getTriggerSpec(), task.getScheduleTaskDefId(), task.getStatus(), task.getAgentId(), task.getCreatedAt(), task.getUpdatedAt(), runs, deliverables);
    }

    private void bindScheduleIfNeeded(TaskDefinition task, CreateTaskRequest request, String tenantId) {
        if (!"SCHEDULED".equals(task.getTriggerType()) && !"CRON".equals(task.getTriggerType())) return;
        if (scheduleTaskService == null) throw new BizException(ErrorCode.VALIDATION_ERROR, "scheduler is unavailable");
        try {
            var spec = objectMapper.readTree(request.triggerSpec());
            String cron = spec.path("cron").asText(spec.path("cronExpr").asText(null));
            if (cron == null || cron.isBlank()) throw new BizException(ErrorCode.VALIDATION_ERROR, "triggerSpec.cron is required");
            ScheduleTaskCreateRequest schedule = new ScheduleTaskCreateRequest();
            schedule.setTaskName(task.getName()); schedule.setTaskDescMd(task.getGoal());
            schedule.setCronExpr(cron); schedule.setTenantId(tenantId); schedule.setExecuteMode("AGENT");
            schedule.setDigitalHumanCode(task.getAgentId()); schedule.setTaskType(task.getTaskType());
            schedule.setPayloadJson(objectMapper.writeValueAsString(java.util.Map.of(
                    "agenticorchaTaskDefinitionId", task.getId().toString())));
            schedule.setOperatorUserId(parseUserId(task.getCreatedBy()));
            task.setScheduleTaskDefId(scheduleTaskService.createTask(schedule));
            taskRepository.save(task);
        } catch (BizException ex) { throw ex; }
        catch (Exception ex) { throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid triggerSpec", ex); }
    }

    private static Long parseUserId(String userId) {
        try { return userId == null ? null : Long.valueOf(userId); }
        catch (NumberFormatException ignored) { return null; }
    }

    private JsonNode readJson(String raw) {
        if (raw == null || raw.isBlank()) return objectMapper.createObjectNode();
        try { return objectMapper.readTree(raw); }
        catch (JsonProcessingException ignored) { return objectMapper.createObjectNode(); }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? "" : value.asText("");
    }

    private TaskRunDto toDto(TaskRun run) {
        return new TaskRunDto(run.getId(), run.getTaskDefinitionId(), run.getStatus(), run.getTriggerSource(), run.getStartedAt(), run.getCompletedAt(), run.getErrorCode(), run.getErrorMessage(), run.getReviewedBy(), run.getReviewedAt(), run.getReviewReason());
    }

    private TaskStepRunDto toDto(TaskStepRun step) {
        return new TaskStepRunDto(step.getId(), step.getStepIndex(), step.getName(), step.getStatus(),
                step.getInputPayload(), step.getOutputPayload(), step.getErrorCode(), step.getErrorMessage(),
                step.getStartedAt(), step.getCompletedAt());
    }

    private BusinessDeliverableDto toDto(com.fip.agenticorcha.console.api.v1.tasks.domain.BusinessDeliverable d) {
        return new BusinessDeliverableDto(d.getId(), d.getType(), d.getName(), d.getVersion(), d.getStatus(),
                d.getQualityStatus(), d.getArtifactId(), d.getResourceUri());
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid deliverable specification");
        }
    }
}
