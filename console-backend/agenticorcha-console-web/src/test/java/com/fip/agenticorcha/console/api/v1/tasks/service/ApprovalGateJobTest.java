package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fip.agenticorcha.console.api.v1.tasks.domain.BusinessDeliverable;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStepRun;
import com.fip.agenticorcha.console.api.v1.tasks.repo.BusinessDeliverableRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskDefinitionRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskStepRunRepository;
import com.fip.agenticorcha.console.integration.fip.DecisionOpsClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 审批门禁作业 —— 提交 + 回读两段。
 *
 * <p><b>提交段</b>把「待审批」的 run 送进 DecisionOps（建案 + 建决策），
 * <b>回读段</b>把审批结果翻译回 run / 产出物的状态。
 *
 * <p><b>三条要钉死的</b>：
 * <ol>
 *   <li><b>幂等键写死</b> —— 作业每 30 秒重试一次，键不固定就会在 DecisionOps 里
 *       堆出一串重复的待审决策；</li>
 *   <li><b>提交成功但回写失败</b> 时下一轮重提撞的是同一个 case / 同一个决策，
 *       所以「再跑一次」不能重复建；</li>
 *   <li><b>回读的三种结局</b>：批准 → 放行；驳回 → 打死；还在等 → 什么都不动。</li>
 *   <li><b>叫停是第四种结局</b>（第 20 轮补）：决策在中枢被撤回 →
 *       run 打死、产出物打死，errorCode 走 {@code APPROVAL_ABORTED}。
 *       不改这一条，run 会永远停在 {@code WAITING_APPROVAL}。</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
class ApprovalGateJobTest {
    @Mock TaskRunRepository runRepository;
    @Mock TaskDefinitionRepository taskRepository;
    @Mock TaskStepRunRepository stepRepository;
    @Mock BusinessDeliverableRepository deliverableRepository;
    @Mock DecisionOpsClient decisionOpsClient;
    @Mock TaskDecisionService taskDecisionService;

    private static final String TENANT = "tenant-a";
    private static final String TENANT_UUID = "11111111-1111-1111-1111-111111111111";
    private static final String WAITING = "WAITING_APPROVAL";

    private ApprovalGateJob job;

    @BeforeEach
    void setUp() {
        job = new ApprovalGateJob(runRepository, taskRepository, stepRepository, deliverableRepository,
                decisionOpsClient, taskDecisionService, TX);
        // @Value 字段在纯单测里不会被注入 —— 默认 0 会让一轮作业的预算瞬间耗尽。
        ReflectionTestUtils.setField(job, "tickBudgetSeconds", 20);
    }

    // ---- 提交段 ----

    @Test
    void submitCreatesCaseAndDecisionAndWritesBackIds() {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID caseId = UUID.randomUUID();
        TaskRun run = waitingRun(runId, taskId);

        stubSubmitCandidates(run, taskId);
        when(decisionOpsClient.createInternalCase(eq(TENANT_UUID), anyString(), any()))
                .thenReturn(Map.of("caseId", caseId.toString()));
        when(decisionOpsClient.createInternalDecision(eq(TENANT_UUID), eq(caseId), anyString(), any()))
                .thenReturn(Map.of("decisionId", 42L));

        job.tick();

        assertEquals(42L, run.getApprovalDecisionId());
        assertEquals(caseId, run.getApprovalCaseId());
        assertNotNull(run.getApprovalSubmittedAt());
    }

    @Test
    void submitUsesFixedIdempotencyKeysAndDoesNotDuplicateOnSecondTick() {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID caseId = UUID.randomUUID();
        TaskRun run = waitingRun(runId, taskId);

        stubSubmitCandidates(run, taskId);
        when(decisionOpsClient.createInternalCase(eq(TENANT_UUID), anyString(), any()))
                .thenReturn(Map.of("caseId", caseId.toString()));
        when(decisionOpsClient.createInternalDecision(eq(TENANT_UUID), eq(caseId), anyString(), any()))
                .thenReturn(Map.of("decisionId", 42L));

        job.tick();

        ArgumentCaptor<String> caseKey = ArgumentCaptor.forClass(String.class);
        verify(decisionOpsClient).createInternalCase(eq(TENANT_UUID), caseKey.capture(), any());
        assertEquals("agenticorcha:run:" + runId + ":case", caseKey.getValue());

        ArgumentCaptor<String> decisionKey = ArgumentCaptor.forClass(String.class);
        verify(decisionOpsClient).createInternalDecision(eq(TENANT_UUID), eq(caseId), decisionKey.capture(), any());
        assertEquals("agenticorcha:run:" + runId, decisionKey.getValue());

        // 再跑一轮：run 上已经有 decisionId，查询不再捞它 → 不会重复建
        job.tick();
        verify(decisionOpsClient, times(1)).createInternalCase(any(), any(), any());
        verify(decisionOpsClient, times(1)).createInternalDecision(any(), any(), any(), any());
    }

    @Test
    void submitWithoutTenantUuid_marksRunFailedInsteadOfHanging() {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        TaskRun run = waitingRun(runId, taskId);
        run.setTenantUuid(null);
        TaskDefinition task = task(taskId);
        task.setTenantUuid(null);

        when(runRepository.findTop50ByStatusAndApprovalDecisionIdIsNullOrderByCreatedAtAsc(WAITING))
                .thenReturn(List.of(run));
        when(runRepository.findTop50ByStatusAndApprovalDecisionIdIsNotNullOrderByCreatedAtAsc(WAITING))
                .thenReturn(List.of());
        when(runRepository.findById(runId)).thenReturn(Optional.of(run));
        when(taskRepository.findByTenantIdAndId(TENANT, taskId)).thenReturn(Optional.of(task));

        job.tick();

        // 提不上去就得明确打死 —— 不能永远占着「待审批」，看着像在等人批，其实没人能批
        assertEquals("FAILED", run.getStatus());
        assertEquals("APPROVAL_TENANT_MISSING", run.getErrorCode());
    }

    // ---- 回读段 ----

    @Test
    void approvedDecisionReleasesRunAndDeliverable() {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        TaskRun run = waitingRun(runId, taskId);
        run.setApprovalDecisionId(42L);
        BusinessDeliverable deliverable = pendingDeliverable(runId);
        TaskStepRun step = waitingStep(runId);

        stubPollCandidates(run, runId);
        stubReleaseTargets(run, runId, deliverable, step);
        when(decisionOpsClient.getInternalDecision(TENANT_UUID, 42L)).thenReturn(Map.of("status", "APPROVED"));

        job.tick();

        assertEquals("SUCCEEDED", run.getStatus());
        assertNotNull(run.getCompletedAt());
        assertNull(run.getErrorCode());
        assertEquals("READY", deliverable.getStatus());
        assertEquals("VERIFIED", deliverable.getQualityStatus());
        assertEquals("SUCCEEDED", step.getStatus());
    }

    @Test
    void rejectedDecisionFailsRunAndRejectsDeliverable() {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        TaskRun run = waitingRun(runId, taskId);
        run.setApprovalDecisionId(42L);
        BusinessDeliverable deliverable = pendingDeliverable(runId);
        TaskStepRun step = waitingStep(runId);

        stubPollCandidates(run, runId);
        stubReleaseTargets(run, runId, deliverable, step);
        when(decisionOpsClient.getInternalDecision(TENANT_UUID, 42L))
                .thenReturn(Map.of("status", "REJECTED", "reason", "数据不可信"));

        job.tick();

        assertEquals("FAILED", run.getStatus());
        assertEquals("APPROVAL_REJECTED", run.getErrorCode());
        assertEquals("数据不可信", run.getErrorMessage());
        assertEquals("REJECTED", deliverable.getStatus());
        assertEquals("REJECTED", deliverable.getQualityStatus());
        assertEquals("FAILED", step.getStatus());
        assertEquals("APPROVAL_REJECTED", step.getErrorCode());
    }

    @Test
    void abortedDecisionFailsRunWithDistinctErrorCode() {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        TaskRun run = waitingRun(runId, taskId);
        run.setApprovalDecisionId(42L);
        BusinessDeliverable deliverable = pendingDeliverable(runId);
        TaskStepRun step = waitingStep(runId);

        stubPollCandidates(run, runId);
        stubReleaseTargets(run, runId, deliverable, step);
        when(decisionOpsClient.getInternalDecision(TENANT_UUID, 42L))
                .thenReturn(Map.of("status", "ABORTED", "reason", "业务方撤回了这次投放"));

        job.tick();

        // 叫停不是「批的人说不通过」—— errorCode 必须与驳回区分开
        assertEquals("FAILED", run.getStatus());
        assertEquals("APPROVAL_ABORTED", run.getErrorCode());
        assertEquals("业务方撤回了这次投放", run.getErrorMessage());
        assertEquals("REJECTED", deliverable.getStatus());
        assertEquals("REJECTED", deliverable.getQualityStatus());
        assertEquals("FAILED", step.getStatus());
        assertEquals("APPROVAL_ABORTED", step.getErrorCode());
    }

    @Test
    void abortedDecisionWithoutReasonUsesFallbackMessage() {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        TaskRun run = waitingRun(runId, taskId);
        run.setApprovalDecisionId(42L);

        stubPollCandidates(run, runId);
        stubReleaseTargets(run, runId, pendingDeliverable(runId), waitingStep(runId));
        when(decisionOpsClient.getInternalDecision(TENANT_UUID, 42L)).thenReturn(Map.of("status", "ABORTED"));

        job.tick();

        assertEquals("FAILED", run.getStatus());
        assertEquals("APPROVAL_ABORTED", run.getErrorCode());
        assertEquals("审批已被叫停", run.getErrorMessage());
    }

    @Test
    void pendingDecisionLeavesEverythingUnchanged() {
        UUID runId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        TaskRun run = waitingRun(runId, taskId);
        run.setApprovalDecisionId(42L);
        BusinessDeliverable deliverable = pendingDeliverable(runId);
        TaskStepRun step = waitingStep(runId);

        stubPollCandidates(run, runId);
        when(decisionOpsClient.getInternalDecision(TENANT_UUID, 42L)).thenReturn(Map.of("status", "PENDING"));

        job.tick();

        // 人还没批 —— 产出物必须还扣着
        assertEquals(WAITING, run.getStatus());
        assertNull(run.getCompletedAt());
        assertEquals("PENDING_APPROVAL", deliverable.getStatus());
        assertEquals("WAITING_APPROVAL", step.getStatus());
    }

    // ---- helpers ----

    private void stubSubmitCandidates(TaskRun run, UUID taskId) {
        // 提交段的查询天然排除「已经有 decisionId」的 run —— 用 thenAnswer 忠实模拟这一点
        when(runRepository.findTop50ByStatusAndApprovalDecisionIdIsNullOrderByCreatedAtAsc(WAITING))
                .thenAnswer(inv -> run.getApprovalDecisionId() == null ? List.of(run) : List.of());
        when(runRepository.findTop50ByStatusAndApprovalDecisionIdIsNotNullOrderByCreatedAtAsc(WAITING))
                .thenReturn(List.of());
        when(runRepository.findById(run.getId())).thenReturn(Optional.of(run));
        when(taskRepository.findByTenantIdAndId(TENANT, taskId)).thenReturn(Optional.of(task(taskId)));
        when(deliverableRepository.findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(TENANT, run.getId()))
                .thenReturn(List.of(pendingDeliverable(run.getId())));
        when(taskDecisionService.buildOptions(any())).thenReturn(List.of(Map.of("name", "周报")));
    }

    private void stubPollCandidates(TaskRun run, UUID runId) {
        when(runRepository.findTop50ByStatusAndApprovalDecisionIdIsNullOrderByCreatedAtAsc(WAITING))
                .thenReturn(List.of());
        when(runRepository.findTop50ByStatusAndApprovalDecisionIdIsNotNullOrderByCreatedAtAsc(WAITING))
                .thenReturn(List.of(run));
    }

    /** 状态落定（批准 / 驳回）时才会去写产出物与步骤 —— 还在等的时候一次都不碰。 */
    private void stubReleaseTargets(TaskRun run, UUID runId, BusinessDeliverable deliverable, TaskStepRun step) {
        when(runRepository.findById(runId)).thenReturn(Optional.of(run));
        when(deliverableRepository.findByTenantIdAndTaskRunIdOrderByCreatedAtDesc(TENANT, runId))
                .thenReturn(List.of(deliverable));
        when(stepRepository.findByTenantIdAndTaskRunIdOrderByStepIndexAsc(TENANT, runId)).thenReturn(List.of(step));
    }

    private TaskRun waitingRun(UUID runId, UUID taskId) {
        TaskRun run = new TaskRun();
        run.setId(runId);
        run.setTenantId(TENANT);
        run.setTenantUuid(TENANT_UUID);
        run.setTaskDefinitionId(taskId);
        run.setStatus(WAITING);
        return run;
    }

    private TaskDefinition task(UUID taskId) {
        TaskDefinition task = new TaskDefinition();
        task.setId(taskId);
        task.setTenantId(TENANT);
        task.setTenantUuid(TENANT_UUID);
        task.setName("销售周报");
        task.setRequiresApproval(true);
        return task;
    }

    private BusinessDeliverable pendingDeliverable(UUID runId) {
        BusinessDeliverable deliverable = new BusinessDeliverable();
        deliverable.setId(UUID.randomUUID());
        deliverable.setTenantId(TENANT);
        deliverable.setTaskRunId(runId);
        deliverable.setType("DOCUMENT");
        deliverable.setName("销售周报结果");
        deliverable.setVersion("v1");
        deliverable.setStatus("PENDING_APPROVAL");
        deliverable.setQualityStatus("UNVERIFIED");
        return deliverable;
    }

    private TaskStepRun waitingStep(UUID runId) {
        TaskStepRun step = new TaskStepRun();
        step.setTenantId(TENANT);
        step.setTaskRunId(runId);
        step.setStepIndex(0);
        step.setName("Agent 会话执行");
        step.setStatus(WAITING);
        return step;
    }

    /** 事务管理器替身 —— 作业里的状态写入各自开一个事务，这里只需要「跑起来」。 */
    private static final PlatformTransactionManager TX = new AbstractPlatformTransactionManager() {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    };
}
