package com.fip.agenticorcha.console.api.v1.tasks.agent;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStatus;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStepRun;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskStepRunRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 失败落库的护栏。
 *
 * <p>最要紧的一条：**已经有结论的 run 不能被后来的失败覆盖**。
 * 审批门禁下 run 会先停在 {@code WAITING_APPROVAL}，这时来一条失败事件
 * （比如轮询那一轮自己报错）如果把它盖成 FAILED，就等于把「等着人批」变成「失败了」——
 * 人批完也放行不了，产出物永远停在 {@code PENDING_APPROVAL}。
 */
@ExtendWith(MockitoExtension.class)
class AgentExecutionFailureListenerTest {

    @Mock TaskRunRepository runRepository;
    @Mock TaskStepRunRepository stepRepository;
    @InjectMocks AgentExecutionFailureListener listener;

    private static TaskRun run(String status) {
        TaskRun run = new TaskRun();
        run.setId(UUID.randomUUID());
        run.setTenantId("tenant-1");
        run.setStatus(status);
        return run;
    }

    @Test
    void pendingRunIsMarkedFailedWithErrorCode() {
        UUID runId = UUID.randomUUID();
        TaskRun run = run("PENDING");
        run.setId(runId);
        when(runRepository.findById(runId)).thenReturn(Optional.of(run));

        listener.onFailure(new AgentExecutionFailureEvent(runId.toString(), "tenant-1",
                "AGENT_LLM_HTTP_ERROR", "direct-llm 调用失败"));

        assertEquals(TaskStatus.FAILED.name(), run.getStatus());
        assertEquals("AGENT_LLM_HTTP_ERROR", run.getErrorCode());
        assertEquals("direct-llm 调用失败", run.getErrorMessage());
        assertNotNull(run.getCompletedAt());
        verify(runRepository).save(run);
    }

    @Test
    void runAlreadyInTerminalStateIsNotOverwritten() {
        UUID runId = UUID.randomUUID();
        TaskRun run = run("WAITING_APPROVAL");
        run.setId(runId);
        when(runRepository.findById(runId)).thenReturn(Optional.of(run));

        listener.onFailure(new AgentExecutionFailureEvent(runId.toString(), "tenant-1", "X", "y"));

        assertEquals(TaskStatus.WAITING_APPROVAL.name(), run.getStatus());
        verify(runRepository, never()).save(any());
    }

    @Test
    void unknownRunIsIgnored() {
        UUID runId = UUID.randomUUID();
        when(runRepository.findById(runId)).thenReturn(Optional.empty());

        listener.onFailure(new AgentExecutionFailureEvent(runId.toString(), "tenant-1", "X", "y"));

        verify(runRepository, never()).save(any());
    }

    @Test
    void tenantMismatchIsIgnored() {
        UUID runId = UUID.randomUUID();
        TaskRun run = run("PENDING");
        run.setId(runId);
        when(runRepository.findById(runId)).thenReturn(Optional.of(run));

        listener.onFailure(new AgentExecutionFailureEvent(runId.toString(), "other-tenant", "X", "y"));

        assertEquals(TaskStatus.PENDING.name(), run.getStatus());
        verify(runRepository, never()).save(any());
    }

    @Test
    void invalidRunIdIsIgnored() {
        listener.onFailure(new AgentExecutionFailureEvent("not-a-uuid", "tenant-1", "X", "y"));

        verify(runRepository, never()).save(any());
    }

    @Test
    void stepRowIsAlsoMarkedFailed() {
        UUID runId = UUID.randomUUID();
        TaskRun run = run("PENDING");
        run.setId(runId);
        when(runRepository.findById(runId)).thenReturn(Optional.of(run));
        when(stepRepository.findByTaskRunIdAndStepIndex(runId, 0)).thenReturn(Optional.empty());

        listener.onFailure(new AgentExecutionFailureEvent(runId.toString(), "tenant-1", "AGENT_LLM_NO_END_FRAME", "流中断"));

        org.mockito.ArgumentCaptor<TaskStepRun> captor =
                org.mockito.ArgumentCaptor.forClass(TaskStepRun.class);
        verify(stepRepository).save(captor.capture());
        TaskStepRun step = captor.getValue();
        assertEquals(TaskStatus.FAILED.name(), step.getStatus());
        assertEquals("AGENT_LLM_NO_END_FRAME", step.getErrorCode());
        assertEquals(runId, step.getTaskRunId());
    }
}
