package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.tasks.domain.BusinessDeliverable;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStepRun;
import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableContentDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableListItemDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.CreateTaskRequest;
import com.fip.agenticorcha.console.api.v1.tasks.dto.DeliverableSpecRequest;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskRunDto;
import com.fip.agenticorcha.console.api.v1.tasks.repo.BusinessDeliverableRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.DeliverableSpecRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskDefinitionRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskStepRunRepository;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.DecisionOpsClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class TaskServiceReviewTest {
    @Mock TaskDefinitionRepository taskRepository;
    @Mock TaskRunRepository runRepository;
    @Mock TaskStepRunRepository stepRunRepository;
    @Mock DeliverableSpecRepository deliverableSpecRepository;
    @Mock BusinessDeliverableRepository deliverableRepository;
    @Mock TaskExecutionPort executionPort;
    @Mock DecisionOpsClient decisionOpsClient;
    @Spy ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks TaskService service;

    @Test
    void rejectReviewPersistsReviewerReasonAndRejectsDeliverable() {
        UUID taskId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        TaskDefinition task = new TaskDefinition();
        task.setId(taskId); task.setTenantId("default-tenant"); task.setTaskType("REVIEW");
        TaskRun run = new TaskRun();
        run.setId(runId); run.setTenantId("default-tenant"); run.setTaskDefinitionId(taskId); run.setStatus("WAITING_REVIEW");
        TaskStepRun step = new TaskStepRun(); step.setStatus("WAITING_REVIEW");
        BusinessDeliverable deliverable = new BusinessDeliverable(); deliverable.setStatus("PENDING_REVIEW");
        when(taskRepository.findByTenantIdAndId("default-tenant", taskId)).thenReturn(Optional.of(task));
        when(runRepository.findByTenantIdAndId("default-tenant", runId)).thenReturn(Optional.of(run));
        when(stepRunRepository.findByTenantIdAndTaskRunIdOrderByStepIndexAsc("default-tenant", runId)).thenReturn(List.of(step));
        when(deliverableRepository.findByTenantIdAndTaskRunIdOrderByCreatedAtDesc("default-tenant", runId)).thenReturn(List.of(deliverable));
        when(runRepository.save(any(TaskRun.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.rejectReview(UserPrincipal.mock("reviewer"), taskId, runId, "金额不一致");

        assertEquals("FAILED", result.status());
        assertEquals("reviewer", run.getReviewedBy());
        assertEquals("金额不一致", run.getReviewReason());
        assertEquals("REJECTED", deliverable.getStatus());
        assertEquals("REJECTED", step.getStatus());
    }

    @Test
    void getConversationContentUsesTenantScopedDeliverable() {
        BusinessDeliverable deliverable = new BusinessDeliverable();
        deliverable.setId(UUID.randomUUID());
        deliverable.setTenantId("default-tenant");
        deliverable.setType("DOCUMENT");
        deliverable.setName("销售日报结果");
        deliverable.setStatus("READY");
        deliverable.setResourceUri("/api/v1/tasks/runs/conversations/conversation-1");
        deliverable.setMetadata("{\"reply\":\"日报正文\",\"history\":\"执行历史\"}");
        when(deliverableRepository.findFirstByTenantIdAndResourceUri(
                "default-tenant", "/api/v1/tasks/runs/conversations/conversation-1"))
                .thenReturn(Optional.of(deliverable));

        BusinessDeliverableContentDto result = service.getConversationContent(
                UserPrincipal.mock("reader"), "conversation-1");

        assertEquals("日报正文", result.content());
        assertEquals("执行历史", result.history());
        assertEquals("READY", result.status());
    }

    @Test
    void listDeliverablesReturnsPagedTenantScopedItems() {
        BusinessDeliverableListItemDto item = new BusinessDeliverableListItemDto(
                UUID.randomUUID(), UUID.randomUUID(), "销售日报", "REPORT", "READY", "销售任务", "/reports/1");
        when(deliverableRepository.search(
                "default-tenant", null, null, null, null, PageRequest.of(0, 20)))
                .thenReturn(new PageImpl<>(List.of(item), PageRequest.of(0, 20), 1));

        var result = service.listDeliverables(
                UserPrincipal.mock("reader"),
                new com.fip.agenticorcha.console.common.page.PageRequest(1, 20),
                null, null, null, null);

        assertEquals(1, result.total());
        assertEquals("销售日报", result.items().get(0).name());
    }

    @Test
    void approvedIterationStartsDecisionOpsBeforeCreatingExecutionRun() {
        UUID caseId = UUID.randomUUID();
        UUID iterationId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        UserPrincipal principal = new UserPrincipal(
                "operator-1", "operator-1", "tenant-1",
                "00000000-0000-0000-0000-000000000001",
                java.util.Set.of("admin"), java.util.Set.of(), java.util.Set.of("agenticorcha"),
                UserPrincipal.SOURCE_MOCK, "Operator", "", "");
        CreateTaskRequest request = new CreateTaskRequest(
                "线索转化率改进", "执行已批准的线索跟进流程优化", "EXECUTION", "agent-1",
                "MANUAL", null, "{}", "{}",
                List.of(new DeliverableSpecRequest("REPORT", "改进执行报告", true, "markdown", null, null)));
        TaskDefinition saved = new TaskDefinition();
        saved.setId(taskId);
        saved.setTenantId("tenant-1");
        when(taskRepository.save(any(TaskDefinition.class))).thenReturn(saved);
        when(taskRepository.findByTenantIdAndId("tenant-1", taskId)).thenReturn(Optional.of(saved));
        when(runRepository.findByTenantIdAndTaskDefinitionIdOrderByCreatedAtDesc(any(), any()))
                .thenReturn(List.of());
        when(runRepository.save(any(TaskRun.class))).thenAnswer(invocation -> {
            TaskRun run = invocation.getArgument(0);
            run.setId(runId);
            return run;
        });
        when(executionPort.execute(any(TaskDefinition.class), any(UUID.class)))
                .thenReturn(new TaskExecutionPort.ExecutionResult("PENDING", null, null));

        TaskRunDto result = service.runApprovedIteration(
                principal, caseId, iterationId, request, "rsi-iteration-1");

        verify(decisionOpsClient).transitionIteration(
                principal, caseId, iterationId, "START_EXECUTION", "rsi-iteration-1");
        assertEquals(runId, result.id());
        assertEquals("PENDING", result.status());
    }

    @Test
    void duplicateApprovedIterationKeyReturnsExistingRunWithoutRemoteReplay() {
        UserPrincipal principal = UserPrincipal.mock("operator-1");
        UUID runId = UUID.randomUUID();
        TaskRun existing = new TaskRun();
        existing.setId(runId);
        existing.setTaskDefinitionId(UUID.randomUUID());
        existing.setTenantId("default-tenant");
        existing.setStatus("RUNNING");
        existing.setTriggerSource("RSI_ITERATION");
        when(runRepository.findByTenantIdAndIdempotencyKey("default-tenant", "rsi-iteration-1"))
                .thenReturn(Optional.of(existing));

        TaskRunDto result = service.runApprovedIteration(
                principal, UUID.randomUUID(), UUID.randomUUID(), null, "rsi-iteration-1");

        assertEquals(runId, result.id());
        assertEquals("RUNNING", result.status());
        verifyNoInteractions(decisionOpsClient, taskRepository, executionPort);
    }
}
