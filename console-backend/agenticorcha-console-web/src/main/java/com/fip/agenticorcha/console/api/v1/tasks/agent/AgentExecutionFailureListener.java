package com.fip.agenticorcha.console.api.v1.tasks.agent;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStatus;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStepRun;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskStepRunRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * 把 agent 执行失败落成 run 的失败终态。
 *
 * <p>只处理**还在飞**的 run（PENDING / RUNNING）：run 已经 SUCCEEDED / CANCELED /
 * WAITING_APPROVAL / WAITING_REVIEW 时再来一条失败，说明有更早的结论了，
 * 这时覆盖会把真结果冲掉 —— 所以只记日志不动数据。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentExecutionFailureListener {

    private final TaskRunRepository runRepository;
    private final TaskStepRunRepository stepRepository;

    @EventListener
    @Transactional
    public void onFailure(AgentExecutionFailureEvent event) {
        if (event == null || event.taskRunId() == null || event.taskRunId().isBlank()) return;
        UUID runId;
        try {
            runId = UUID.fromString(event.taskRunId());
        } catch (IllegalArgumentException ex) {
            log.warn("invalid taskRunId={}", event.taskRunId());
            return;
        }
        TaskRun run = runRepository.findById(runId).orElse(null);
        if (run == null) {
            log.warn("agent failure for unknown taskRunId={}", event.taskRunId());
            return;
        }
        if (event.tenantId() != null && !event.tenantId().equals(run.getTenantId())) {
            log.warn("agent failure tenant mismatch taskRunId={} expected={}", event.taskRunId(), run.getTenantId());
            return;
        }
        if (!TaskStatus.PENDING.name().equals(run.getStatus())
                && !TaskStatus.RUNNING.name().equals(run.getStatus())) {
            log.info("ignore agent failure for taskRunId={} status={}", event.taskRunId(), run.getStatus());
            return;
        }

        Instant now = Instant.now();
        run.setStatus(TaskStatus.FAILED.name());
        run.setCompletedAt(now);
        run.setErrorCode(event.errorCode());
        run.setErrorMessage(event.errorMessage());
        runRepository.save(run);

        TaskStepRun step = stepRepository.findByTaskRunIdAndStepIndex(runId, 0).orElseGet(TaskStepRun::new);
        step.setTenantId(run.getTenantId());
        step.setTaskRunId(runId);
        step.setStepIndex(0);
        step.setName("Agent 会话执行");
        step.setStatus(TaskStatus.FAILED.name());
        step.setStartedAt(step.getStartedAt() == null ? run.getStartedAt() : step.getStartedAt());
        step.setCompletedAt(now);
        step.setErrorCode(event.errorCode());
        step.setErrorMessage(event.errorMessage());
        stepRepository.save(step);

        log.warn("agent execution failed taskRunId={} errorCode={} message={}",
                event.taskRunId(), event.errorCode(), event.errorMessage());
    }
}
