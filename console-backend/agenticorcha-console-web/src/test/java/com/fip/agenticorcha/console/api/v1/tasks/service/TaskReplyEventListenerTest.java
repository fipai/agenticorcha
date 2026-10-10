package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStepRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.BusinessDeliverable;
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
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Spy;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TaskReplyEventListenerTest {
    @Mock TaskRunRepository runRepository;
    @Mock TaskDefinitionRepository taskRepository;
    @Mock TaskStepRunRepository stepRepository;
    @Mock BusinessDeliverableRepository deliverableRepository;
    @Mock DeliverableSpecRepository specRepository;
    @Spy ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks TaskReplyEventListener listener;

    @Test
    void projectsMessageAndFileResultAndIsIdempotent() throws Exception {
        UUID runId = UUID.randomUUID();
        TaskRun run = new TaskRun(); run.setId(runId); run.setTenantId("tenant-a");
        run.setTaskDefinitionId(UUID.randomUUID()); run.setStatus("PENDING");
        TaskDefinition task = new TaskDefinition(); task.setId(run.getTaskDefinitionId());
        task.setTenantId("tenant-a"); task.setName("销售周报");
        when(runRepository.findById(runId)).thenReturn(Optional.of(run));
        when(taskRepository.findByTenantIdAndId("tenant-a", task.getId())).thenReturn(Optional.of(task));
        when(stepRepository.findByTaskRunIdAndStepIndex(runId, 0)).thenReturn(Optional.empty());
        when(deliverableRepository.findFirstByTenantIdAndTaskRunIdAndTypeOrderByCreatedAtAsc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(specRepository.findByTenantIdAndTaskDefinitionIdOrderByCreatedAtAsc(any(), any())).thenReturn(List.of());

        StructuredTaskReplyEvent event = new StructuredTaskReplyEvent(runId.toString(), "tenant-a", "conv-1", "q-1",
                "周报正文", "markdown", "[{\"role\":\"assistant\"}]",
                new ObjectMapper().readTree("{\"file_url\":\"https://files.example/report.xlsx\"}"));
        listener.onReply(event);
        listener.onReply(event);

        ArgumentCaptor<TaskRun> runCaptor = ArgumentCaptor.forClass(TaskRun.class);
        verify(runRepository, times(2)).save(runCaptor.capture());
        assertEquals("SUCCEEDED", runCaptor.getValue().getStatus());
        ArgumentCaptor<BusinessDeliverable> deliverableCaptor = ArgumentCaptor.forClass(BusinessDeliverable.class);
        verify(deliverableRepository, times(4)).save(deliverableCaptor.capture());
        assertTrue(deliverableCaptor.getAllValues().stream().anyMatch(d -> "DATASET".equals(d.getType())
                && "https://files.example/report.xlsx".equals(d.getResourceUri())));
    }

    @Test
    void ignoresCrossTenantReply() {
        UUID runId = UUID.randomUUID();
        TaskRun run = new TaskRun(); run.setId(runId); run.setTenantId("tenant-a");
        when(runRepository.findById(runId)).thenReturn(Optional.of(run));
        listener.onReply(new StructuredTaskReplyEvent(runId.toString(), "tenant-b", null, null, "x", "text", null, null));
        verifyNoInteractions(taskRepository, stepRepository, deliverableRepository, specRepository);
    }

    @Test
    void reviewTaskWaitsForHumanDecisionAfterAgentReply() {
        UUID runId = UUID.randomUUID();
        TaskRun run = new TaskRun(); run.setId(runId); run.setTenantId("tenant-a");
        run.setTaskDefinitionId(UUID.randomUUID()); run.setStatus("RUNNING");
        TaskDefinition task = new TaskDefinition(); task.setId(run.getTaskDefinitionId());
        task.setTenantId("tenant-a"); task.setName("合同审核"); task.setTaskType("REVIEW");
        when(runRepository.findById(runId)).thenReturn(Optional.of(run));
        when(taskRepository.findByTenantIdAndId("tenant-a", task.getId())).thenReturn(Optional.of(task));
        when(stepRepository.findByTaskRunIdAndStepIndex(runId, 0)).thenReturn(Optional.empty());
        when(deliverableRepository.findFirstByTenantIdAndTaskRunIdAndTypeOrderByCreatedAtAsc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(specRepository.findByTenantIdAndTaskDefinitionIdOrderByCreatedAtAsc(any(), any())).thenReturn(List.of());

        listener.onReply(new StructuredTaskReplyEvent(runId.toString(), "tenant-a", "conv-1", "q-1",
                "请审核合同", "text", null, null));

        assertEquals("WAITING_REVIEW", run.getStatus());
        assertEquals(null, run.getCompletedAt());
    }
}
