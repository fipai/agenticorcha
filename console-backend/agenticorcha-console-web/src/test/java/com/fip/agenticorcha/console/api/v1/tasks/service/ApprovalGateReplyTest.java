package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.tasks.domain.BusinessDeliverable;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStepRun;
import com.fip.agenticorcha.console.api.v1.tasks.repo.BusinessDeliverableRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.DeliverableSpecRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskDefinitionRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskStepRunRepository;
import com.fip.chatbot.schedule.event.StructuredTaskReplyEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 审批门禁的「产出物扣住」那半段 —— agent 跑完之后发生了什么。
 *
 * <p><b>要钉死的事</b>：门禁任务跑完，产出物**不能**变成 READY。
 * 它得停在 {@code PENDING_APPROVAL}，run 停在 {@code WAITING_APPROVAL}，
 * 直到 DecisionOps 那边人批了才放行。
 *
 * <p><b>为什么要单独测</b>：这个语义一旦退化成「跑完就 READY」，
 * 审批就只是个旁路的人工盖章 —— 产出物在人批之前已经生效了，门禁形同虚设。
 *
 * <p><b>对照组</b>：不带门禁的普通任务仍然直接 SUCCEEDED + READY，
 * 证明这次改动没有把正常任务一起扣住。
 */
@ExtendWith(MockitoExtension.class)
class ApprovalGateReplyTest {
    @Mock TaskRunRepository runRepository;
    @Mock TaskDefinitionRepository taskRepository;
    @Mock TaskStepRunRepository stepRepository;
    @Mock BusinessDeliverableRepository deliverableRepository;
    @Mock DeliverableSpecRepository specRepository;
    @Spy ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks TaskReplyEventListener listener;

    private static final String TENANT = "tenant-a";

    @Test
    void approvalGatedTask_holdsRunAndBothDeliverablesUntilApproved() throws Exception {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        TaskRun run = runningRun(runId, taskId);
        TaskDefinition task = task(taskId);
        task.setRequiresApproval(true);

        when(runRepository.findById(runId)).thenReturn(Optional.of(run));
        when(taskRepository.findByTenantIdAndId(TENANT, taskId)).thenReturn(Optional.of(task));
        when(stepRepository.findByTaskRunIdAndStepIndex(runId, 0)).thenReturn(Optional.empty());
        when(deliverableRepository.findFirstByTenantIdAndTaskRunIdAndTypeOrderByCreatedAtAsc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(specRepository.findByTenantIdAndTaskDefinitionIdOrderByCreatedAtAsc(any(), any())).thenReturn(List.of());

        listener.onReply(replyWithFile(runId));

        // run 停在待审批 —— 不是终态
        assertEquals("WAITING_APPROVAL", run.getStatus());
        assertNull(run.getCompletedAt());

        // 两个产出物都要扣住：消息体 + 文件
        ArgumentCaptor<BusinessDeliverable> deliverableCaptor = ArgumentCaptor.forClass(BusinessDeliverable.class);
        verify(deliverableRepository, times(2)).save(deliverableCaptor.capture());
        List<BusinessDeliverable> saved = deliverableCaptor.getAllValues();
        assertTrue(saved.stream().allMatch(d -> "PENDING_APPROVAL".equals(d.getStatus())),
                "两个产出物都必须扣住，不能是 READY: " + saved.stream().map(BusinessDeliverable::getStatus).toList());
        assertTrue(saved.stream().anyMatch(d -> "DATASET".equals(d.getType())));

        // 步骤也停在待审批
        ArgumentCaptor<TaskStepRun> stepCaptor = ArgumentCaptor.forClass(TaskStepRun.class);
        verify(stepRepository).save(stepCaptor.capture());
        assertEquals("WAITING_APPROVAL", stepCaptor.getValue().getStatus());
    }

    @Test
    void lateReplyDoesNotOverrideWaitingApproval() throws Exception {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        TaskRun run = runningRun(runId, taskId);
        run.setStatus("WAITING_APPROVAL");
        TaskDefinition task = task(taskId);
        task.setRequiresApproval(true);

        when(runRepository.findById(runId)).thenReturn(Optional.of(run));

        listener.onReply(replyWithFile(runId));

        // 迟到的回复不能把「待审批」覆盖成 SUCCEEDED —— 覆盖了产出物就会在人批之前生效
        assertEquals("WAITING_APPROVAL", run.getStatus());
        verify(runRepository, never()).save(any());
        verifyNoInteractions(taskRepository, stepRepository, deliverableRepository, specRepository);
    }

    @Test
    void taskWithoutGate_stillSucceedsAndReleasesDeliverable() {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        TaskRun run = runningRun(runId, taskId);
        TaskDefinition task = task(taskId);

        when(runRepository.findById(runId)).thenReturn(Optional.of(run));
        when(taskRepository.findByTenantIdAndId(TENANT, taskId)).thenReturn(Optional.of(task));
        when(stepRepository.findByTaskRunIdAndStepIndex(runId, 0)).thenReturn(Optional.empty());
        when(deliverableRepository.findFirstByTenantIdAndTaskRunIdAndTypeOrderByCreatedAtAsc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(specRepository.findByTenantIdAndTaskDefinitionIdOrderByCreatedAtAsc(any(), any())).thenReturn(List.of());

        listener.onReply(new StructuredTaskReplyEvent(runId.toString(), TENANT, "conv-1", "q-1",
                "周报正文", "markdown", null, null));

        // 对照组：普通任务没被这次改动带偏
        assertEquals("SUCCEEDED", run.getStatus());
        ArgumentCaptor<BusinessDeliverable> deliverableCaptor = ArgumentCaptor.forClass(BusinessDeliverable.class);
        verify(deliverableRepository).save(deliverableCaptor.capture());
        assertEquals("READY", deliverableCaptor.getValue().getStatus());
    }

    private TaskRun runningRun(UUID runId, UUID taskId) {
        TaskRun run = new TaskRun();
        run.setId(runId);
        run.setTenantId(TENANT);
        run.setTaskDefinitionId(taskId);
        run.setStatus("RUNNING");
        return run;
    }

    private TaskDefinition task(UUID taskId) {
        TaskDefinition task = new TaskDefinition();
        task.setId(taskId);
        task.setTenantId(TENANT);
        task.setName("销售周报");
        task.setTaskType("AUTOMATIC");
        return task;
    }

    private StructuredTaskReplyEvent replyWithFile(UUID runId) throws Exception {
        return new StructuredTaskReplyEvent(runId.toString(), TENANT, "conv-1", "q-1",
                "周报正文", "markdown", null,
                new ObjectMapper().readTree("{\"file_url\":\"https://files.example/report.xlsx\"}"));
    }
}
