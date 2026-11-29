package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskRun;
import com.fip.agenticorcha.console.api.v1.tasks.dto.CreateTaskRequest;
import com.fip.agenticorcha.console.api.v1.tasks.dto.DeliverableSpecRequest;
import com.fip.agenticorcha.console.api.v1.tasks.dto.SubmitDecisionRequest;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskRunDetailDto;
import com.fip.agenticorcha.console.api.v1.tasks.dto.TaskRunDto;
import com.fip.agenticorcha.console.api.v1.tasks.repo.BusinessDeliverableRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.DeliverableSpecRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskDefinitionRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskStepRunRepository;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.DecisionOpsClient;
import com.fip.chatbot.schedule.domain.ScheduleTaskDef;
import com.fip.chatbot.schedule.domain.ScheduleTaskInstance;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 审批门禁的三条边界路径 —— 人工提交、建任务校验、调度跳过。
 *
 * <p>这三条都不是「主流程」，但每一条漏了都会让闭环变形：
 * <ul>
 *   <li><b>人工提交</b>：门禁任务的决策由系统自动提交，人再手工提一条 → 两份决策，
 *       人批的那份和系统交的那份对不上；</li>
 *   <li><b>建任务校验</b>：REVIEW 与审批门禁两道门禁挂在同一个产出物上会打架；</li>
 *   <li><b>调度跳过</b>：上一条还等审批时又新建一条 → 每次调度堆一条新待审决策，
 *       人要批的清单越滚越长。</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class ApprovalGatePathsTest {

    private static final String TENANT = "tenant-a";
    private static final String TENANT_UUID = "11111111-1111-1111-1111-111111111111";

    @Mock TaskDefinitionRepository taskRepository;
    @Mock TaskRunRepository runRepository;
    @Mock TaskStepRunRepository stepRunRepository;
    @Mock DeliverableSpecRepository deliverableSpecRepository;
    @Mock BusinessDeliverableRepository deliverableRepository;
    @Mock TaskExecutionPort executionPort;
    @Mock TaskService taskService;
    @Mock DecisionOpsClient decisionOpsClient;

    // ---- 人工提交路径 ----

    @Test
    void manualSubmitOnApprovalGatedRun_isRejectedWithGuidance() {
        UUID taskId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        TaskDecisionService service = new TaskDecisionService(taskService, decisionOpsClient);
        when(taskService.runDetail(any(), eq(taskId), eq(runId)))
                .thenReturn(new TaskRunDetailDto(runDto(runId, taskId, "WAITING_APPROVAL"), List.of(), List.of()));

        BizException ex = assertThrows(BizException.class, () -> service.submit(
                principal(), taskId, runId,
                new SubmitDecisionRequest(UUID.randomUUID(), BigDecimal.ZERO, BigDecimal.ZERO, "手工提一条", null),
                "manual-key"));

        assertEquals(ErrorCode.RESOURCE_CONFLICT, ex.getCode());
        assertTrue(ex.getMessage().contains("审批门禁"),
                "报错要告诉人走审批中心，而不是只说冲突: " + ex.getMessage());
        // 冲突的时候不能偷偷把决策递出去
        verify(decisionOpsClient, never()).createDecision(any(), any(), anyString(), any());
    }

    @Test
    void manualSubmitAfterGateApproved_isRejectedToo() {
        UUID taskId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        TaskDecisionService service = new TaskDecisionService(taskService, decisionOpsClient);
        // 批完之后 run 已经 SUCCEEDED —— 只看状态就漏了，得看有没有带决策号
        TaskRunDto approved = new TaskRunDto(runId, taskId, "SUCCEEDED", "MANUAL", null, null, null, null,
                null, null, null, 42L, UUID.randomUUID(), java.time.Instant.now());
        when(taskService.runDetail(any(), eq(taskId), eq(runId)))
                .thenReturn(new TaskRunDetailDto(approved, List.of(), List.of()));

        BizException ex = assertThrows(BizException.class, () -> service.submit(
                principal(), taskId, runId,
                new SubmitDecisionRequest(UUID.randomUUID(), BigDecimal.ZERO, BigDecimal.ZERO, "批完再提一条", null),
                "manual-key-2"));

        assertEquals(ErrorCode.RESOURCE_CONFLICT, ex.getCode());
        verify(decisionOpsClient, never()).createDecision(any(), any(), anyString(), any());
    }

    // ---- 建任务校验 ----

    @Test
    void reviewTaskWithApprovalGate_isRejectedAtCreation() {
        TaskService service = new TaskService(taskRepository, runRepository, stepRunRepository,
                deliverableSpecRepository, deliverableRepository, executionPort, new ObjectMapper());

        CreateTaskRequest request = new CreateTaskRequest("合同审核", "审核合同", "REVIEW", "agent-1",
                "MANUAL", null, null, null,
                List.of(new DeliverableSpecRequest("DOCUMENT", "审核意见", true, "pdf", null, null)),
                true);

        BizException ex = assertThrows(BizException.class, () -> service.create(principal(), request));

        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
        assertTrue(ex.getMessage().contains("互斥"),
                "两道门禁互相打架，要在建任务时就挡住: " + ex.getMessage());
        verify(taskRepository, never()).save(any());
    }

    @Test
    void approvalGateWithoutTenantUuid_isRejectedAtCreation() {
        TaskService service = new TaskService(taskRepository, runRepository, stepRunRepository,
                deliverableSpecRepository, deliverableRepository, executionPort, new ObjectMapper());

        UserPrincipal noUuid = new UserPrincipal("u-1", "u-1", TENANT, null,
                Set.of("admin"), Set.of(), Set.of("agenticorcha"), UserPrincipal.SOURCE_JWT, "u", "", "");
        CreateTaskRequest request = new CreateTaskRequest("销售周报", "出周报", "AUTOMATIC", "agent-1",
                "MANUAL", null, null, null,
                List.of(new DeliverableSpecRequest("DOCUMENT", "周报", true, "pdf", null, null)),
                true);

        BizException ex = assertThrows(BizException.class, () -> service.create(noUuid, request));

        // DecisionOps 只认真 UUID —— 没有 UUID 就永远提不上去，宁可建任务时就拒
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getCode());
        assertTrue(ex.getMessage().contains("tenant_uuid"), ex.getMessage());
    }

    // ---- 调度跳过 ----

    @Test
    void schedulerSkipsNewRunWhilePreviousOneWaitsForApproval() {
        UUID taskId = UUID.randomUUID();
        ConsoleScheduledTaskRunLauncher launcher = new ConsoleScheduledTaskRunLauncher();
        ReflectionTestUtils.setField(launcher, "taskRepository", taskRepository);
        ReflectionTestUtils.setField(launcher, "runRepository", runRepository);

        TaskDefinition task = new TaskDefinition();
        task.setId(taskId);
        task.setTenantId(TENANT);
        task.setTenantUuid(TENANT_UUID);
        task.setName("销售周报");
        task.setRequiresApproval(true);

        TaskRun pending = new TaskRun();
        pending.setId(UUID.randomUUID());
        pending.setTenantId(TENANT);
        pending.setTaskDefinitionId(taskId);
        pending.setStatus("WAITING_APPROVAL");

        when(taskRepository.findByTenantIdAndId(TENANT, taskId)).thenReturn(Optional.of(task));
        when(runRepository.findByTenantIdAndIdempotencyKey(eq(TENANT), anyString())).thenReturn(Optional.empty());
        when(runRepository.findFirstByTenantIdAndTaskDefinitionIdAndStatusOrderByCreatedAtDesc(
                TENANT, taskId, "WAITING_APPROVAL")).thenReturn(Optional.of(pending));

        StructuredAgentExecutionRequest request = launcher.launch(
                taskId.toString(), "SCHEDULE", instance(), definition());

        assertNotNull(request.getSkipReason());
        assertTrue(request.getSkipReason().contains("等待审批"), request.getSkipReason());
        // 跳过必须是真的「不执行」—— 返回 null 会退回旧 webhook 通道照样把 agent 跑起来
        assertNull(request.getTaskRunId());
        verify(runRepository, never()).save(any());
    }

    @Test
    void schedulerCreatesNewRunWhenNoApprovalIsPending() {
        UUID taskId = UUID.randomUUID();
        ConsoleScheduledTaskRunLauncher launcher = new ConsoleScheduledTaskRunLauncher();
        ReflectionTestUtils.setField(launcher, "taskRepository", taskRepository);
        ReflectionTestUtils.setField(launcher, "runRepository", runRepository);

        TaskDefinition task = new TaskDefinition();
        task.setId(taskId);
        task.setTenantId(TENANT);
        task.setTenantUuid(TENANT_UUID);
        task.setName("销售周报");
        task.setRequiresApproval(true);

        when(taskRepository.findByTenantIdAndId(TENANT, taskId)).thenReturn(Optional.of(task));
        when(runRepository.findByTenantIdAndIdempotencyKey(eq(TENANT), anyString())).thenReturn(Optional.empty());
        when(runRepository.findFirstByTenantIdAndTaskDefinitionIdAndStatusOrderByCreatedAtDesc(
                TENANT, taskId, "WAITING_APPROVAL")).thenReturn(Optional.empty());
        when(runRepository.save(any())).thenAnswer(inv -> {
            TaskRun saved = inv.getArgument(0);
            if (saved.getId() == null) saved.setId(UUID.randomUUID());
            return saved;
        });

        StructuredAgentExecutionRequest request = launcher.launch(
                taskId.toString(), "SCHEDULE", instance(), definition());

        // 对照组：没有待审批的 run 时照常新建执行
        assertNull(request.getSkipReason());
        assertNotNull(request.getTaskRunId());
    }

    // ---- helpers ----

    private UserPrincipal principal() {
        return new UserPrincipal("u-1", "u-1", TENANT, TENANT_UUID,
                Set.of("admin"), Set.of(), Set.of("agenticorcha"), UserPrincipal.SOURCE_JWT, "u", "", "");
    }

    private TaskRunDto runDto(UUID runId, UUID taskId, String status) {
        return new TaskRunDto(runId, taskId, status, "MANUAL", null, null, null, null,
                null, null, null, null, null, null);
    }

    private ScheduleTaskDef definition() {
        ScheduleTaskDef definition = new ScheduleTaskDef();
        definition.setTenantId(TENANT);
        return definition;
    }

    private ScheduleTaskInstance instance() {
        ScheduleTaskInstance instance = new ScheduleTaskInstance();
        instance.setTraceId("trace-1");
        return instance;
    }
}
