package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fip.agenticorcha.console.api.v1.tasks.domain.BusinessDeliverable;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStatus;
import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableDto;
import com.fip.agenticorcha.console.api.v1.tasks.repo.BusinessDeliverableRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskDefinitionRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskStepRunRepository;
import com.fip.agenticorcha.console.integration.fip.DecisionOpsClient;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 审批门禁作业 —— 把「产出物扣住」那半段闭环接上。
 *
 * <p>两段，合成一个作业：
 * <ul>
 *   <li><b>提交</b>：run 停在 {@code WAITING_APPROVAL} 且还没有决策 →
 *       在 DecisionOps 建案 + 建决策，把 decisionId 回写到 run；</li>
 *   <li><b>回读</b>：已提交 → 读决策状态 → {@code APPROVED} 放行（产出物 READY）、
 *       {@code REJECTED} 打死（产出物 REJECTED）、
 *       {@code ABORTED} 打死（产出物 REJECTED，errorCode = APPROVAL_ABORTED）。</li>
 * </ul>
 *
 * <p><b>为什么自己一条线程</b>：全局 {@code @Scheduled} 调度器只有一个线程
 * （全仓没有 {@code ThreadPoolTaskScheduler}），而本作业每轮要发 HTTP
 * （DecisionOps 读超时 5s）。ECS 只有 1.6GB RAM，跨服务调用偶发 6~30 秒慢调用 ——
 * 塞进全局调度器，一次慢调用就会拖住其它所有定时任务（现有 200ms/500ms/5s 的 job）。
 * 一条 daemon 线程不是一条常驻进程，代价可忽略。
 *
 * <p><b>为什么幂等键是固定的</b>：{@code agenticorcha:run:{runId}} 这类键写死，
 * 于是「提交成功但回写失败」时下一轮重提拿到的是同一个 case / 同一个决策，
 * 不会在 DecisionOps 里堆出一串重复的待审决策。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "agenticorcha.approval.gate.enabled", havingValue = "true")
public class ApprovalGateJob {

    /**
     * 决策 JSON 里的门禁标记 —— DecisionOps 靠它认出「这是 agent 的审批门禁决策」。
     *
     * <p>没有这个标记，DecisionOps 批准时会按普通业务决策建一条
     * {@code APPLY_AD_BUDGET} 执行任务（sleep + 15% 随机失败 + 随机 ROI），
     * 那是一条根本没发生的业务执行记录。
     */
    static final String DECISION_KIND = "AGENT_APPROVAL";
    static final String DECISION_KIND_FIELD = "decision_kind";

    private final TaskRunRepository runRepository;
    private final TaskDefinitionRepository taskRepository;
    private final TaskStepRunRepository stepRepository;
    private final BusinessDeliverableRepository deliverableRepository;
    private final DecisionOpsClient decisionOpsClient;
    private final TaskDecisionService taskDecisionService;
    private final TransactionTemplate txTemplate;

    @Value("${agenticorcha.approval.gate.period-ms:30000}")
    private long periodMs;

    @Value("${agenticorcha.approval.gate.initial-delay-ms:15000}")
    private long initialDelayMs;

    /** 一轮作业的时间预算 —— 超了就留给下一轮，别让一条慢调用把整轮拖死。 */
    @Value("${agenticorcha.approval.gate.tick-budget-seconds:20}")
    private int tickBudgetSeconds;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "approval-gate");
        t.setDaemon(true);
        return t;
    });

    public ApprovalGateJob(TaskRunRepository runRepository,
                           TaskDefinitionRepository taskRepository,
                           TaskStepRunRepository stepRepository,
                           BusinessDeliverableRepository deliverableRepository,
                           DecisionOpsClient decisionOpsClient,
                           TaskDecisionService taskDecisionService,
                           PlatformTransactionManager transactionManager) {
        this.runRepository = runRepository;
        this.taskRepository = taskRepository;
        this.stepRepository = stepRepository;
        this.deliverableRepository = deliverableRepository;
        this.decisionOpsClient = decisionOpsClient;
        this.taskDecisionService = taskDecisionService;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    @PostConstruct
    void start() {
        scheduler.scheduleWithFixedDelay(this::tickSafely, initialDelayMs, periodMs, TimeUnit.MILLISECONDS);
        log.info("approval gate job started: period={}ms initialDelay={}ms", periodMs, initialDelayMs);
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
    }

    /** 作业里任何异常都不能让任务被取消 —— {@code scheduleWithFixedDelay} 遇异常会永久停掉。 */
    private void tickSafely() {
        try {
            tick();
        } catch (Throwable ex) {
            log.error("approval gate tick failed", ex);
        }
    }

    void tick() {
        Instant deadline = Instant.now().plusSeconds(tickBudgetSeconds);
        submitPending(deadline);
        pollSubmitted(deadline);
    }

    // ---- 提交段 ----

    private void submitPending(Instant deadline) {
        List<TaskRun> candidates = runRepository
                .findTop50ByStatusAndApprovalDecisionIdIsNullOrderByCreatedAtAsc(TaskStatus.WAITING_APPROVAL.name());
        for (TaskRun run : candidates) {
            if (Instant.now().isAfter(deadline)) {
                log.warn("approval gate: submit budget exhausted, {} run(s) deferred to next round", candidates.size());
                return;
            }
            try {
                submitOne(run);
            } catch (Exception ex) {
                // 一条失败不能带塌整轮 —— 下一轮还会再试（幂等键固定，不会重复建）。
                log.warn("approval gate: submit failed run={} err={}", run.getId(), ex.toString());
            }
        }
    }

    private void submitOne(TaskRun run) {
        TaskDefinition task = taskRepository.findByTenantIdAndId(run.getTenantId(), run.getTaskDefinitionId()).orElse(null);
        if (task == null) {
            markUnrecoverable(run, "APPROVAL_TASK_MISSING", "任务定义已不存在，无法提交审批");
            return;
        }
        // run 上的是建 run 时从任务定义继承下来的；老 run 可能是空 —— 退到任务定义上找。
        String tenantUuid = firstNonBlank(run.getTenantUuid(), task.getTenantUuid());
        if (tenantUuid == null) {
            markUnrecoverable(run, "APPROVAL_TENANT_MISSING", "run 缺少 tenant_uuid，无法提交 DecisionOps");
            return;
        }
        List<BusinessDeliverable> deliverables = deliverableRepository
                .findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(run.getTenantId(), run.getId());
        if (deliverables.isEmpty()) {
            markUnrecoverable(run, "APPROVAL_NO_DELIVERABLE", "本次执行没有产出物，无可审批");
            return;
        }

        Map<String, Object> caseBody = new LinkedHashMap<>();
        caseBody.put("scenarioId", "agenticorcha-" + task.getId());
        caseBody.put("source", "AGENTICORCHA");
        caseBody.put("submit", true);
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("task_id", task.getId().toString());
        snapshot.put("run_id", run.getId().toString());
        snapshot.put("task_name", task.getName());
        caseBody.put("contractSnapshot", snapshot);

        Map<String, Object> caseResp = decisionOpsClient.createInternalCase(tenantUuid, caseKey(run), caseBody);
        UUID caseId = UUID.fromString(String.valueOf(caseResp.get("caseId")));

        Map<String, Object> decisionJson = new LinkedHashMap<>();
        decisionJson.put("options", taskDecisionService.buildOptions(toDtos(deliverables)));
        decisionJson.put("source", "AGENTICORCHA");
        decisionJson.put("task_run_id", run.getId().toString());
        decisionJson.put(DECISION_KIND_FIELD, DECISION_KIND);

        Map<String, Object> decisionBody = new LinkedHashMap<>();
        decisionBody.put("decisionDate", LocalDate.now().toString());
        decisionBody.put("totalBudget", 0);
        decisionBody.put("totalAllocated", 0);
        decisionBody.put("summary", "Agent 产出物待审批 · " + task.getName());
        decisionBody.put("decisionJson", decisionJson);

        Map<String, Object> decisionResp = decisionOpsClient
                .createInternalDecision(tenantUuid, caseId, decisionKey(run), decisionBody);
        Long decisionId = toDecisionId(decisionResp.get("decisionId"));

        markSubmitted(run, caseId, decisionId);
        log.info("approval gate: submitted run={} case={} decision={}", run.getId(), caseId, decisionId);
    }

    private String caseKey(TaskRun run) {
        return "agenticorcha:run:" + run.getId() + ":case";
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) return first;
        if (second != null && !second.isBlank()) return second;
        return null;
    }

    private String decisionKey(TaskRun run) {
        return "agenticorcha:run:" + run.getId();
    }

    private Long toDecisionId(Object raw) {
        if (raw instanceof Number n) return n.longValue();
        return Long.parseLong(String.valueOf(raw));
    }

    private List<BusinessDeliverableDto> toDtos(List<BusinessDeliverable> deliverables) {
        return deliverables.stream()
                .map(d -> new BusinessDeliverableDto(d.getId(), d.getType(), d.getName(), d.getVersion(),
                        d.getStatus(), d.getQualityStatus(), d.getArtifactId(), d.getResourceUri()))
                .toList();
    }

    // ---- 回读段 ----

    private void pollSubmitted(Instant deadline) {
        List<TaskRun> candidates = runRepository
                .findTop50ByStatusAndApprovalDecisionIdIsNotNullOrderByCreatedAtAsc(TaskStatus.WAITING_APPROVAL.name());
        for (TaskRun run : candidates) {
            if (Instant.now().isAfter(deadline)) {
                log.warn("approval gate: poll budget exhausted, {} run(s) deferred to next round", candidates.size());
                return;
            }
            try {
                Map<String, Object> resp = decisionOpsClient
                        .getInternalDecision(run.getTenantUuid(), run.getApprovalDecisionId());
                Object rawStatus = resp.get("status");
                String decisionStatus = rawStatus == null ? "" : String.valueOf(rawStatus);
                if ("APPROVED".equals(decisionStatus)) {
                    markApproved(run);
                    log.info("approval gate: approved run={} decision={}", run.getId(), run.getApprovalDecisionId());
                } else if ("REJECTED".equals(decisionStatus)) {
                    markRejected(run, reasonOf(resp, "审批被驳回"));
                    log.info("approval gate: rejected run={} decision={}", run.getId(), run.getApprovalDecisionId());
                } else if ("ABORTED".equals(decisionStatus)) {
                    // 决策在中枢被叫停 —— 不改消费方的话，这条 run 会永远停在 WAITING_APPROVAL，
                    // 产出物永远 PENDING_APPROVAL，界面上看着像还在等审批，其实人已经撤回了。
                    markAborted(run, reasonOf(resp, "审批已被叫停"));
                    log.info("approval gate: aborted run={} decision={}", run.getId(), run.getApprovalDecisionId());
                }
            } catch (Exception ex) {
                log.warn("approval gate: poll failed run={} err={}", run.getId(), ex.toString());
            }
        }
    }

    private String reasonOf(Map<String, Object> resp, String fallback) {
        Object reason = resp.get("reason");
        if (reason == null) reason = resp.get("comment");
        String text = reason == null ? null : String.valueOf(reason);
        return (text == null || text.isBlank()) ? fallback : text;
    }

    // ---- 状态写入（各成一个事务，HTTP 不在事务里） ----

    private void markSubmitted(TaskRun run, UUID caseId, Long decisionId) {
        txTemplate.executeWithoutResult(status -> {
            TaskRun current = runRepository.findById(run.getId()).orElse(null);
            if (current == null || current.getApprovalDecisionId() != null) return;
            current.setApprovalCaseId(caseId);
            current.setApprovalDecisionId(decisionId);
            current.setApprovalSubmittedAt(Instant.now());
            runRepository.save(current);
        });
    }

    private void markApproved(TaskRun run) {
        txTemplate.executeWithoutResult(status -> {
            TaskRun current = runRepository.findById(run.getId()).orElse(null);
            if (current == null || !TaskStatus.WAITING_APPROVAL.name().equals(current.getStatus())) return;
            Instant now = Instant.now();
            current.setStatus(TaskStatus.SUCCEEDED.name());
            current.setCompletedAt(now);
            current.setErrorCode(null);
            current.setErrorMessage(null);
            runRepository.save(current);
            stepRepository.findByTenantIdAndTaskRunIdOrderByStepIndexAsc(current.getTenantId(), current.getId())
                    .forEach(step -> {
                        step.setStatus(TaskStatus.SUCCEEDED.name());
                        step.setCompletedAt(now);
                        step.setErrorCode(null);
                        step.setErrorMessage(null);
                        stepRepository.save(step);
                    });
            deliverableRepository.findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(current.getTenantId(), current.getId())
                    .forEach(deliverable -> {
                        if ("PENDING_APPROVAL".equals(deliverable.getStatus())) {
                            deliverable.setStatus("READY");
                            deliverable.setQualityStatus("VERIFIED");
                            deliverableRepository.save(deliverable);
                        }
                    });
        });
    }

    private void markRejected(TaskRun run, String reason) {
        txTemplate.executeWithoutResult(status -> {
            TaskRun current = runRepository.findById(run.getId()).orElse(null);
            if (current == null || !TaskStatus.WAITING_APPROVAL.name().equals(current.getStatus())) return;
            Instant now = Instant.now();
            current.setStatus(TaskStatus.FAILED.name());
            current.setCompletedAt(now);
            current.setErrorCode("APPROVAL_REJECTED");
            current.setErrorMessage(reason);
            runRepository.save(current);
            stepRepository.findByTenantIdAndTaskRunIdOrderByStepIndexAsc(current.getTenantId(), current.getId())
                    .forEach(step -> {
                        step.setStatus(TaskStatus.FAILED.name());
                        step.setCompletedAt(now);
                        step.setErrorCode("APPROVAL_REJECTED");
                        step.setErrorMessage(reason);
                        stepRepository.save(step);
                    });
            deliverableRepository.findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(current.getTenantId(), current.getId())
                    .forEach(deliverable -> {
                        if ("PENDING_APPROVAL".equals(deliverable.getStatus())) {
                            deliverable.setStatus("REJECTED");
                            deliverable.setQualityStatus("REJECTED");
                            deliverableRepository.save(deliverable);
                        }
                    });
        });
    }

    /**
     * 决策在中枢被叫停 —— 与驳回同构，但 code 与文案不同。
     *
     * <p>叫停不是「批的人说不通过」，是「批过之后又被撤回」，
     * 所以 errorCode 走 {@code APPROVAL_ABORTED} 而不是复用 {@code APPROVAL_REJECTED}。
     */
    private void markAborted(TaskRun run, String reason) {
        txTemplate.executeWithoutResult(status -> {
            TaskRun current = runRepository.findById(run.getId()).orElse(null);
            if (current == null || !TaskStatus.WAITING_APPROVAL.name().equals(current.getStatus())) return;
            Instant now = Instant.now();
            current.setStatus(TaskStatus.FAILED.name());
            current.setCompletedAt(now);
            current.setErrorCode("APPROVAL_ABORTED");
            current.setErrorMessage(reason);
            runRepository.save(current);
            stepRepository.findByTenantIdAndTaskRunIdOrderByStepIndexAsc(current.getTenantId(), current.getId())
                    .forEach(step -> {
                        step.setStatus(TaskStatus.FAILED.name());
                        step.setCompletedAt(now);
                        step.setErrorCode("APPROVAL_ABORTED");
                        step.setErrorMessage(reason);
                        stepRepository.save(step);
                    });
            deliverableRepository.findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(current.getTenantId(), current.getId())
                    .forEach(deliverable -> {
                        if ("PENDING_APPROVAL".equals(deliverable.getStatus())) {
                            deliverable.setStatus("REJECTED");
                            deliverable.setQualityStatus("REJECTED");
                            deliverableRepository.save(deliverable);
                        }
                    });
        });
    }

    /**
     * 补不上就明确打死 —— 不能让一条永远提不上去的 run 永远占着「待审批」，
     * 界面上看着像在等人批，其实根本没人能批。
     */
    private void markUnrecoverable(TaskRun run, String errorCode, String errorMessage) {
        txTemplate.executeWithoutResult(status -> {
            TaskRun current = runRepository.findById(run.getId()).orElse(null);
            if (current == null || !TaskStatus.WAITING_APPROVAL.name().equals(current.getStatus())) return;
            current.setStatus(TaskStatus.FAILED.name());
            current.setCompletedAt(Instant.now());
            current.setErrorCode(errorCode);
            current.setErrorMessage(errorMessage);
            runRepository.save(current);
            log.error("approval gate: run={} cannot be submitted: {}", current.getId(), errorMessage);
        });
    }
}
