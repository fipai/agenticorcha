package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.tasks.domain.BusinessDeliverable;
import com.fip.agenticorcha.console.api.v1.tasks.domain.DeliverableSpec;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStatus;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStepRun;
import com.fip.agenticorcha.console.api.v1.tasks.repo.BusinessDeliverableRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.DeliverableSpecRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskDefinitionRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskStepRunRepository;
import com.fip.chatbot.schedule.event.StructuredTaskReplyEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** 将旧异步会话的消息和文件引用投影为任务执行结果。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TaskReplyEventListener {
    private final TaskRunRepository runRepository;
    private final TaskDefinitionRepository taskRepository;
    private final TaskStepRunRepository stepRepository;
    private final BusinessDeliverableRepository deliverableRepository;
    private final DeliverableSpecRepository specRepository;
    private final ObjectMapper objectMapper;

    @EventListener
    @Transactional
    public void onReply(StructuredTaskReplyEvent event) {
        if (event == null || event.getTaskRunId() == null) return;
        UUID runId;
        try { runId = UUID.fromString(event.getTaskRunId()); }
        catch (IllegalArgumentException ex) { log.warn("invalid taskRunId={}", event.getTaskRunId()); return; }
        TaskRun run = runRepository.findById(runId).orElse(null);
        if (run == null || (event.getTenantId() != null && !event.getTenantId().equals(run.getTenantId()))) return;
        if ("CANCELED".equals(run.getStatus())) {
            log.info("ignore late reply for canceled taskRunId={}", event.getTaskRunId());
            return;
        }
        // 已被审批门禁扣住的 run：迟到的回复不能把 WAITING_APPROVAL 覆盖掉。
        // 覆盖掉的话产出物会在人批之前就变成 READY —— 门禁形同虚设。
        if (TaskStatus.WAITING_APPROVAL.name().equals(run.getStatus())) {
            log.info("ignore late reply for approval-gated taskRunId={}", event.getTaskRunId());
            return;
        }
        TaskDefinition task = taskRepository.findByTenantIdAndId(run.getTenantId(), run.getTaskDefinitionId()).orElse(null);
        if (task == null) return;
        Instant now = Instant.now();
        boolean requiresApproval = Boolean.TRUE.equals(task.getRequiresApproval());
        boolean requiresReview = !requiresApproval && "REVIEW".equalsIgnoreCase(task.getTaskType());
        // 三种门禁产出三种终态：审批门禁 → 产出物扣住（人批了才生效）；
        // 本机复核 → 产出物等人看一眼；都没有 → 直接生效。
        String gateStatus = requiresApproval ? TaskStatus.WAITING_APPROVAL.name()
                : requiresReview ? TaskStatus.WAITING_REVIEW.name() : TaskStatus.SUCCEEDED.name();
        String deliverableStatus = requiresApproval ? "PENDING_APPROVAL"
                : requiresReview ? "PENDING_REVIEW" : "READY";
        boolean held = requiresApproval || requiresReview;

        run.setStatus(gateStatus);
        run.setStartedAt(run.getStartedAt() == null ? now : run.getStartedAt());
        run.setCompletedAt(held ? null : now); run.setErrorCode(null); run.setErrorMessage(null); runRepository.save(run);

        TaskStepRun step = stepRepository.findByTaskRunIdAndStepIndex(runId, 0).orElseGet(TaskStepRun::new);
        step.setTenantId(run.getTenantId()); step.setTaskRunId(runId); step.setStepIndex(0);
        step.setName("Agent 会话执行"); step.setStatus(gateStatus);
        step.setStartedAt(step.getStartedAt() == null ? run.getStartedAt() : step.getStartedAt());
        step.setCompletedAt(held ? null : now); step.setOutputPayload(event.getReply()); stepRepository.save(step);

        String type = resolveType(task);
        BusinessDeliverable message = deliverableRepository
                .findFirstByTenantIdAndTaskRunIdAndTypeOrderByCreatedAtAsc(run.getTenantId(), runId, type)
                .orElseGet(BusinessDeliverable::new);
        message.setTenantId(run.getTenantId()); message.setTaskRunId(runId); message.setType(type);
        message.setName(task.getName() + "结果"); message.setVersion("v1"); message.setStatus(deliverableStatus);
        message.setQualityStatus("UNVERIFIED"); message.setResourceUri(conversationUri(event));
        message.setMetadata(metadata(event)); deliverableRepository.save(message);

        JsonNode extra = objectMapper.valueToTree(event.getExtraParams());
        JsonNode history = readTree(event.getHistoryContent());
        String fileUrl = findFirstString(extra, "file_url", "download_url", "resource_uri", "url");
        if (fileUrl == null) fileUrl = findFirstString(history, "file_url", "download_url", "resource_uri", "url");
        if (fileUrl != null && !fileUrl.equals(message.getResourceUri())) {
            BusinessDeliverable file = deliverableRepository
                    .findFirstByTenantIdAndTaskRunIdAndTypeOrderByCreatedAtAsc(run.getTenantId(), runId, "DATASET")
                    .orElseGet(BusinessDeliverable::new);
            file.setTenantId(run.getTenantId()); file.setTaskRunId(runId); file.setType("DATASET");
            file.setName(task.getName() + "文件结果"); file.setVersion("v1"); file.setStatus(deliverableStatus);
            file.setQualityStatus("UNVERIFIED"); file.setResourceUri(fileUrl);
            file.setMetadata(metadata(event)); deliverableRepository.save(file);
        }
    }

    private String resolveType(TaskDefinition task) {
        return specRepository.findByTenantIdAndTaskDefinitionIdOrderByCreatedAtAsc(task.getTenantId(), task.getId())
                .stream().findFirst().map(DeliverableSpec::getType).orElse("DOCUMENT");
    }

    private String conversationUri(StructuredTaskReplyEvent event) {
        return event.getConversationId() == null ? null : "/api/v1/tasks/runs/conversations/" + event.getConversationId();
    }

    private String metadata(StructuredTaskReplyEvent event) {
        try {
            return objectMapper.writeValueAsString(Map.of("reply", event.getReply() == null ? "" : event.getReply(),
                    "contentType", event.getContentType() == null ? "" : event.getContentType(),
                    "history", event.getHistoryContent() == null ? "" : event.getHistoryContent(),
                    "extra", event.getExtraParams() == null ? Map.of() : event.getExtraParams()));
        } catch (Exception ex) { return "{}"; }
    }

    private String findFirstString(JsonNode node, String... names) {
        if (node == null || node.isNull()) return null;
        if (node.isObject()) {
            for (String name : names) if (node.hasNonNull(name) && node.get(name).isTextual()) return node.get(name).asText();
            Iterator<JsonNode> values = node.elements();
            while (values.hasNext()) { String found = findFirstString(values.next(), names); if (found != null) return found; }
        } else if (node.isArray()) for (JsonNode item : node) { String found = findFirstString(item, names); if (found != null) return found; }
        return null;
    }

    private JsonNode readTree(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return objectMapper.readTree(raw); }
        catch (Exception ignored) { return null; }
    }
}
