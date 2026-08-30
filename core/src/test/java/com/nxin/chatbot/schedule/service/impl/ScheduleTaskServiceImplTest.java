package com.nxin.chatbot.schedule.service.impl;

import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleTaskDefDao;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.domain.TaskExecutionResult;
import com.nxin.chatbot.schedule.dto.SchedulePageRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskCreateRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskOperateRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskUpdateRequest;
import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;
import com.nxin.chatbot.schedule.service.CompanyTaskSyncService;
import com.nxin.chatbot.schedule.service.ExecutionChannelService;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import com.nxin.chatbot.schedule.support.ScheduleTaskSseNotifier;
import com.nxin.chatbot.schedule.service.ScheduleExecutorService;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Date;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleTaskServiceImplTest {

    @Mock
    private ScheduleTaskDefDao scheduleTaskDefDao;
    @Mock
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Mock
    private ScheduleRedisSupport scheduleRedisSupport;
    @Mock
    private CompanyTaskSyncService companyTaskSyncService;
    @Mock
    private ScheduleProperties scheduleProperties;
    @Mock
    private FunctionDetailService functionDetailService;
    @Mock
    private ExecutionChannelService executionChannelService;
    @Mock
    private ScheduleExecutorService scheduleExecutorService;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ScheduleTaskSseNotifier scheduleTaskSseNotifier;

    @InjectMocks
    private ScheduleTaskServiceImpl scheduleTaskService;

    @SuppressWarnings("unchecked")
    private void stubExecutorService(Long userId) {
        when(scheduleExecutorService.listActiveUserIds(anyLong())).thenReturn(List.of(userId));
        when(scheduleExecutorService.resolveStrategy(any())).thenReturn(com.nxin.chatbot.schedule.enums.ExecutorRouteStrategyEnum.ALL);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(stringRedisTemplate.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);
    }

    @Test
    void updateTask_shouldRescheduleWhenTaskActive() {
        stubExecutorService(200L);
        ScheduleTaskDef current = new ScheduleTaskDef();
        current.setId(20L);
        current.setCreatedBy(100L);
        current.setIsDeleted(0);
        current.setStatus(1);
        current.setTaskName("old");
        current.setCronExpr("0 0 9 * * ?");
        current.setExecutorUserId(100L);
        current.setPushType(1);

        ScheduleTaskDef latest = new ScheduleTaskDef();
        latest.setId(20L);
        latest.setCreatedBy(100L);
        latest.setIsDeleted(0);
        latest.setStatus(1);
        latest.setTaskName("new");
        latest.setOnceTriggerTime(new Date(System.currentTimeMillis() + 60_000));
        latest.setExecutorUserId(200L);
        latest.setPushType(1);

        ScheduleTaskUpdateRequest req = new ScheduleTaskUpdateRequest();
        req.setTaskDefId(20L);
        req.setTaskName("new");
        req.setCronExpr("");
        req.setOnceTriggerTime(latest.getOnceTriggerTime());
        req.setExecutorUserId(200L);
        req.setOperatorUserId(100L);

        when(scheduleTaskDefDao.selectByPrimaryKey(20L)).thenReturn(current, latest);
        when(scheduleTaskDefDao.updateByPrimaryKeySelective(any(ScheduleTaskDef.class))).thenReturn(1);
        when(scheduleTaskInstanceDao.listPendingByTaskDefId(anyLong())).thenReturn(List.of());
        when(scheduleTaskInstanceDao.listPendingByTaskDefIdAndExecutor(anyLong(), anyLong())).thenReturn(List.of());

        int n = scheduleTaskService.updateTask(req);

        Assertions.assertEquals(1, n);
        verify(scheduleTaskDefDao).updateByPrimaryKeySelective(argThat(def ->
                def.getId().equals(20L) && "new".equals(def.getTaskName()) && def.getExecutorUserId().equals(200L)));
        verify(scheduleTaskInstanceDao).insertSelective(argThat(inst ->
                inst.getTaskDefId().equals(20L) && inst.getExecutorUserId().equals(200L)));
        verify(scheduleRedisSupport).zaddDelayed(anyLong(), anyLong());
    }

    @Test
    void resumeTask_shouldUseLatestDefFromDb() {
        stubExecutorService(100L);
        ScheduleTaskDef oldDef = new ScheduleTaskDef();
        oldDef.setId(11L);
        oldDef.setCreatedBy(100L);
        oldDef.setIsDeleted(0);
        oldDef.setStatus(0);
        oldDef.setOnceTriggerTime(new Date(System.currentTimeMillis() + 60_000));
        oldDef.setExecutorUserId(100L);

        ScheduleTaskDef latestDef = new ScheduleTaskDef();
        latestDef.setId(11L);
        latestDef.setCreatedBy(100L);
        latestDef.setIsDeleted(0);
        latestDef.setStatus(1);
        latestDef.setOnceTriggerTime(new Date(System.currentTimeMillis() + 120_000));
        latestDef.setExecutorUserId(100L);

        when(scheduleTaskDefDao.selectByPrimaryKey(11L)).thenReturn(oldDef, latestDef);
        when(scheduleTaskDefDao.updateStatusById(eq(11L), eq(1), eq(100L), any())).thenReturn(1);
        when(scheduleTaskInstanceDao.listPendingByTaskDefId(anyLong())).thenReturn(List.of());
        when(scheduleTaskInstanceDao.listPendingByTaskDefIdAndExecutor(anyLong(), anyLong())).thenReturn(List.of());

        scheduleTaskService.resumeTask(11L, 100L);

        verify(scheduleTaskInstanceDao).insertSelective(argThat(inst ->
                inst.getTaskDefId().equals(11L) && inst.getExecutorUserId().equals(100L)));
        verify(scheduleRedisSupport).zaddDelayed(anyLong(), anyLong());
    }

    @Test
    void cancelInstance_shouldRejectWhenOperatorNotExecutor() {
        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(99L);
        inst.setTaskDefId(1L);
        inst.setExecutorUserId(200L);
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(1L);
        def.setCreatedBy(300L);
        when(scheduleTaskInstanceDao.selectByPrimaryKey(99L)).thenReturn(inst);
        when(scheduleTaskDefDao.selectByPrimaryKey(1L)).thenReturn(def);

        Assertions.assertThrows(NonRetryableScheduleException.class,
                () -> scheduleTaskService.cancelInstance(99L, 100L));

        verify(scheduleRedisSupport, never()).zremDelayed(anyLong());
    }

    @Test
    void triggerNow_shouldExecuteDirectlyWithoutDelayedQueue() {
        stubExecutorService(100L);
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(30L);
        def.setCreatedBy(100L);
        def.setIsDeleted(0);
        def.setStatus(1);
        def.setExecutorUserId(100L);
        def.setOnceTriggerTime(new Date(System.currentTimeMillis() + 60_000));
        when(scheduleTaskDefDao.selectByPrimaryKey(30L)).thenReturn(def);
        when(scheduleTaskInstanceDao.casUpdateStatus(eq(1L), eq(0), eq(2), any(), eq("trigger-now"))).thenReturn(1);
        doAnswer(invocation -> {
            ScheduleTaskInstance inst = invocation.getArgument(0);
            inst.setId(1L);
            return 1;
        }).when(scheduleTaskInstanceDao).insertSelective(any(ScheduleTaskInstance.class));
        when(executionChannelService.execute(any(ScheduleTaskInstance.class), eq(def)))
                .thenReturn(TaskExecutionResult.builder().success(true).resultCode("OK")
                        .resultMessage("triggered").resultConversationId("c1").build());

        long id = scheduleTaskService.triggerNow(30L, 100L);

        Assertions.assertEquals(1L, id);
        verify(executionChannelService).execute(any(ScheduleTaskInstance.class), eq(def));
        verify(scheduleTaskInstanceDao).markSuccess(eq(1L), anyString(), anyString(), anyLong(), eq("c1"), any());
        verify(scheduleRedisSupport, never()).zaddDelayed(anyLong(), anyLong());
    }

    @Test
    void triggerNow_shouldUseProvidedTraceIdAndConversationId() {
        stubExecutorService(100L);
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(31L);
        def.setCreatedBy(100L);
        def.setIsDeleted(0);
        def.setStatus(1);
        def.setExecutorUserId(100L);
        def.setOnceTriggerTime(new Date(System.currentTimeMillis() + 60_000));
        when(scheduleTaskDefDao.selectByPrimaryKey(31L)).thenReturn(def);
        when(scheduleTaskInstanceDao.casUpdateStatus(eq(2L), eq(0), eq(2), any(), eq("trigger-now"))).thenReturn(1);
        doAnswer(invocation -> {
            ScheduleTaskInstance inst = invocation.getArgument(0);
            inst.setId(2L);
            return 1;
        }).when(scheduleTaskInstanceDao).insertSelective(any(ScheduleTaskInstance.class));
        when(executionChannelService.execute(any(ScheduleTaskInstance.class), eq(def)))
                .thenReturn(TaskExecutionResult.builder().success(true).resultCode("OK")
                        .resultMessage("triggered").resultConversationId("c2").build());

        ScheduleTaskOperateRequest req = new ScheduleTaskOperateRequest();
        req.setTaskDefId(31L);
        req.setTraceId("trace-now-31");
        req.setResultConversationId("conv-now-31");
        long id = scheduleTaskService.triggerNow(req, 100L);

        Assertions.assertEquals(2L, id);
        verify(scheduleTaskInstanceDao).insertSelective(argThat(inst ->
                "trace-now-31".equals(inst.getTraceId()) && "conv-now-31".equals(inst.getResultConversationId())));
    }

    @Test
    void triggerNow_shouldFailAndNotifyWhenExecutionFails() {
        stubExecutorService(100L);
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(32L);
        def.setCreatedBy(100L);
        def.setIsDeleted(0);
        def.setStatus(1);
        def.setExecutorUserId(100L);
        def.setDigitalHumanCode("dh001");
        def.setOnceTriggerTime(new Date(System.currentTimeMillis() + 60_000));
        when(scheduleTaskDefDao.selectByPrimaryKey(32L)).thenReturn(def);
        when(scheduleTaskInstanceDao.casUpdateStatus(eq(3L), eq(0), eq(2), any(), eq("trigger-now"))).thenReturn(1);
        doAnswer(invocation -> {
            ScheduleTaskInstance inst = invocation.getArgument(0);
            inst.setId(3L);
            return 1;
        }).when(scheduleTaskInstanceDao).insertSelective(any(ScheduleTaskInstance.class));
        when(executionChannelService.execute(any(ScheduleTaskInstance.class), eq(def)))
                .thenReturn(TaskExecutionResult.builder().success(false).resultCode("TOKEN_FAIL")
                        .resultMessage("STS 响应为空").build());

        ScheduleTaskOperateRequest req = new ScheduleTaskOperateRequest();
        req.setTaskDefId(32L);
        req.setTraceId("trace-fail");
        req.setResultConversationId("conv-fail");

        NonRetryableScheduleException ex = Assertions.assertThrows(NonRetryableScheduleException.class,
                () -> scheduleTaskService.triggerNow(req, 100L));
        Assertions.assertTrue(ex.getMessage().contains("数据权限票据"));
        verify(scheduleTaskInstanceDao).markFailed(eq(3L), eq("TOKEN_FAIL"), anyString(), anyLong(), any());
        verify(scheduleTaskSseNotifier).pushImmediateFailure(eq("trace-fail"), eq("conv-fail"), eq("dh001"), anyString());
    }

    @Test
    void listMyTaskConversations_shouldContainTaskInfoAndStatus() {
        SchedulePageRequest req = new SchedulePageRequest();
        req.setUserId(200L);
        req.setPageNum(0);
        req.setPageSize(20);

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(11L);
        inst.setTaskDefId(88L);
        inst.setStatus(3);
        inst.setResultConversationId("conv-88");
        inst.setTraceId("trace-88");
        when(scheduleTaskInstanceDao.countByExecutorUserIdWithConversation(req)).thenReturn(1);
        when(scheduleTaskInstanceDao.listByExecutorUserId(req)).thenReturn(List.of(inst));

        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(88L);
        def.setTaskName("巡检任务");
        def.setStatus(1);
        def.setIsDeleted(0);
        when(scheduleTaskDefDao.selectByIds(anyList())).thenReturn(List.of(def));

        JSONObject result = scheduleTaskService.listMyTaskConversations(req);
        Assertions.assertEquals(1, result.getIntValue("total"));
        @SuppressWarnings("unchecked")
        List<JSONObject> list = (List<JSONObject>) result.get("list");
        Assertions.assertEquals(1, list.size());
        JSONObject item = list.get(0);
        Assertions.assertEquals(88L, item.getLong("taskDefId"));
        Assertions.assertEquals("巡检任务", item.getString("taskName"));
        Assertions.assertEquals(1, item.getIntValue("taskStatus"));
        Assertions.assertEquals("ENABLED", item.getString("taskDisplayStatus"));
    }

    @Test
    void listMyTaskConversations_shouldMarkDeletedTaskStatus() {
        SchedulePageRequest req = new SchedulePageRequest();
        req.setUserId(200L);
        req.setPageNum(0);
        req.setPageSize(20);

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(12L);
        inst.setTaskDefId(99L);
        inst.setResultConversationId("conv-99");
        when(scheduleTaskInstanceDao.countByExecutorUserIdWithConversation(req)).thenReturn(1);
        when(scheduleTaskInstanceDao.listByExecutorUserId(req)).thenReturn(List.of(inst));

        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(99L);
        def.setTaskName("已删任务");
        def.setStatus(0);
        def.setIsDeleted(1);
        when(scheduleTaskDefDao.selectByIds(anyList())).thenReturn(List.of(def));

        JSONObject result = scheduleTaskService.listMyTaskConversations(req);
        @SuppressWarnings("unchecked")
        List<JSONObject> list = (List<JSONObject>) result.get("list");
        Assertions.assertEquals("DELETED", list.get(0).getString("taskDisplayStatus"));
    }

    @Test
    void onInstanceSuccessForCron_shouldReplaceExistingPendingBeforeNextEnqueue() {
        stubExecutorService(100L);
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(21L);
        def.setStatus(1);
        def.setIsDeleted(0);
        def.setCronExpr("5 0 10 * * ?");
        def.setExecutorUserId(100L);
        def.setExecutorRouteStrategy("ALL");
        def.setExecutorStaggerSeconds(0);

        ScheduleTaskInstance finished = new ScheduleTaskInstance();
        finished.setId(500L);
        finished.setTaskDefId(21L);
        finished.setPlanTriggerTime(new Date());
        finished.setStaggerIndex(0);

        ScheduleTaskInstance pending = new ScheduleTaskInstance();
        pending.setId(501L);
        pending.setStatus(0);

        when(scheduleTaskDefDao.selectByPrimaryKey(21L)).thenReturn(def);
        when(scheduleTaskInstanceDao.listPendingByTaskDefIdAndExecutor(21L, 100L)).thenReturn(List.of(pending));
        doAnswer(invocation -> {
            ScheduleTaskInstance inst = invocation.getArgument(0);
            inst.setId(502L);
            return 1;
        }).when(scheduleTaskInstanceDao).insertSelective(any(ScheduleTaskInstance.class));

        scheduleTaskService.onInstanceSuccessForCron(def, finished);

        verify(scheduleRedisSupport).zremDelayed(501L);
        verify(scheduleTaskInstanceDao).markCancelledByStatuses(eq(501L), any(), eq("登记唯一待执行实例"),
                eq(0), eq(1), eq(2));
        verify(scheduleTaskInstanceDao, times(1)).insertSelective(any(ScheduleTaskInstance.class));
        verify(scheduleRedisSupport, times(1)).zaddDelayed(eq(502L), anyLong());
    }

    @Test
    void onInstanceSuccessForCron_shouldDeferRenewWhenAllStrategyPeersStillPending() {
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(44L);
        def.setStatus(1);
        def.setIsDeleted(0);
        def.setCronExpr("0 40 14 * * ?");
        def.setExecutorRouteStrategy("ALL");
        def.setExecutorStaggerSeconds(30);

        Date base = new Date(1_781_750_400_000L);
        ScheduleTaskInstance finished = new ScheduleTaskInstance();
        finished.setId(966L);
        finished.setTaskDefId(44L);
        finished.setPlanTriggerTime(base);
        finished.setStaggerIndex(0);

        ScheduleTaskInstance peerPending = new ScheduleTaskInstance();
        peerPending.setId(967L);
        peerPending.setPlanTriggerTime(new Date(base.getTime() + 7_500L));

        when(scheduleExecutorService.listActiveUserIds(44L)).thenReturn(
                List.of(1668129L, 1673225L, 1815976L, 2427808L, 2834897L));
        when(scheduleExecutorService.resolveStrategy(any())).thenReturn(
                com.nxin.chatbot.schedule.enums.ExecutorRouteStrategyEnum.ALL);
        when(scheduleTaskDefDao.selectByPrimaryKey(44L)).thenReturn(def);
        when(scheduleTaskInstanceDao.listPendingByTaskDefId(44L)).thenReturn(List.of(peerPending));

        scheduleTaskService.onInstanceSuccessForCron(def, finished);

        verify(scheduleTaskInstanceDao, never()).insertSelective(any());
        verify(scheduleRedisSupport, never()).zaddDelayed(anyLong(), anyLong());
    }

    @Test
    void createTask_shouldRejectOnceTriggerTimeBeforeNow() {
        ScheduleTaskCreateRequest req = new ScheduleTaskCreateRequest();
        req.setTaskName("once");
        req.setOnceTriggerTime(new Date(System.currentTimeMillis() - 60_000));
        req.setExecutorUserId(100L);
        req.setPushType(1);
        req.setPayloadJson("{\"groupId\":\"1\",\"enterpriseId\":\"2\"}");

        Assertions.assertThrows(NonRetryableScheduleException.class, () -> scheduleTaskService.createTask(req));
    }
}
