package com.nxin.chatbot.schedule.service.impl;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleTaskDefDao;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.enums.TaskStatusEnum;
import com.nxin.chatbot.schedule.exception.RetryableScheduleException;
import com.nxin.chatbot.schedule.service.CompanyTaskSyncService;
import com.nxin.chatbot.schedule.service.ExecutionChannelService;
import com.nxin.chatbot.schedule.service.ScheduleTaskService;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import com.nxin.chatbot.schedule.support.ScheduleStreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleExecuteServiceImplTest {

    @Mock
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Mock
    private ScheduleTaskDefDao scheduleTaskDefDao;
    @Mock
    private ExecutionChannelService executionChannelService;
    @Mock
    private CompanyTaskSyncService companyTaskSyncService;
    @Mock
    private ScheduleStreamSupport scheduleStreamSupport;
    @Mock
    private ScheduleProperties scheduleProperties;
    @Mock
    private ScheduleTaskService scheduleTaskService;
    @Mock
    private ScheduleRedisSupport scheduleRedisSupport;

    @InjectMocks
    private ScheduleExecuteServiceImpl scheduleExecuteService;

    @Test
    void consumeAndExecuteOne_shouldCreateRetryInstanceWhenRetryableAndRemaining() {
        @SuppressWarnings("unchecked")
        MapRecord<String, String, String> record = mock(MapRecord.class);
        when(record.getId()).thenReturn(RecordId.of("1-1"));
        when(record.getValue()).thenReturn(Map.of("taskInstanceId", "101"));
        when(scheduleStreamSupport.getConsumerName()).thenReturn("w-1");

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(101L);
        inst.setTaskDefId(501L);
        inst.setStatus(TaskStatusEnum.READY.getCode());
        inst.setRetryCount(0);
        inst.setExecutorUserId(999L);
        inst.setExecuteMode("AGENT");
        inst.setTaskSource("MANUAL_CREATED");

        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(501L);
        def.setRetryMax(2);
        def.setRetryBackoff("5s,30s,120s");

        when(scheduleTaskInstanceDao.selectByPrimaryKey(101L)).thenReturn(inst);
        when(scheduleTaskInstanceDao.casUpdateStatus(eq(101L), eq(TaskStatusEnum.READY.getCode()), eq(TaskStatusEnum.RUNNING.getCode()), any(), eq("w-1")))
                .thenReturn(1);
        when(scheduleTaskDefDao.selectByPrimaryKey(501L)).thenReturn(def);
        when(executionChannelService.execute(any(), any())).thenThrow(new RetryableScheduleException("mock retryable"));
        doAnswer(invocation -> {
            ScheduleTaskInstance retry = invocation.getArgument(0);
            retry.setId(201L);
            return 1;
        }).when(scheduleTaskInstanceDao).insertSelective(any(ScheduleTaskInstance.class));

        scheduleExecuteService.consumeAndExecuteOne(record);

        verify(scheduleTaskInstanceDao).markFailed(eq(101L), eq("RE"), eq("mock retryable"), anyLong(), any());
        verify(scheduleTaskService).clearPendingInstances(eq(501L), eq(999L), eq("失败重试重排"));
        verify(scheduleTaskInstanceDao).insertSelective(argThat(retry ->
                retry.getTaskDefId().equals(501L)
                        && retry.getRetryCount() == 1
                        && retry.getStatus() == TaskStatusEnum.INIT.getCode()
        ));
        verify(scheduleRedisSupport).zaddDelayed(eq(201L), anyLong());
        verify(companyTaskSyncService).enqueueAfterInit(any(ScheduleTaskInstance.class));
        verify(scheduleStreamSupport).acknowledge(record);
    }

    @Test
    void consumeAndExecuteOne_shouldSendDlqWhenRetryExhausted() {
        @SuppressWarnings("unchecked")
        MapRecord<String, String, String> record = mock(MapRecord.class);
        when(record.getId()).thenReturn(RecordId.of("2-1"));
        when(record.getValue()).thenReturn(Map.of("taskInstanceId", "102"));
        when(scheduleStreamSupport.getConsumerName()).thenReturn("w-2");

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(102L);
        inst.setTaskDefId(502L);
        inst.setStatus(TaskStatusEnum.READY.getCode());
        inst.setRetryCount(2);
        inst.setExecutorUserId(888L);

        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(502L);
        def.setRetryMax(2);
        def.setRetryBackoff("5s,30s,120s");

        when(scheduleTaskInstanceDao.selectByPrimaryKey(102L)).thenReturn(inst);
        when(scheduleTaskInstanceDao.casUpdateStatus(eq(102L), eq(TaskStatusEnum.READY.getCode()), eq(TaskStatusEnum.RUNNING.getCode()), any(), eq("w-2")))
                .thenReturn(1);
        when(scheduleTaskDefDao.selectByPrimaryKey(502L)).thenReturn(def);
        when(executionChannelService.execute(any(), any())).thenThrow(new RetryableScheduleException("retry exhausted"));

        scheduleExecuteService.consumeAndExecuteOne(record);

        verify(scheduleRedisSupport).addToDlq(eq(102L), contains("retry_exhausted:"), eq(0L));
        verify(scheduleTaskInstanceDao, never()).insertSelective(any(ScheduleTaskInstance.class));
        verify(scheduleStreamSupport).acknowledge(record);
    }

    @Test
    void pollAndExecute_shouldUseListModeWhenConfigured() {
        when(scheduleProperties.isEnabled()).thenReturn(true);
        when(scheduleProperties.isListReadyQueueMode()).thenReturn(true);
        when(scheduleProperties.getWorkerReadCount()).thenReturn(2);
        when(scheduleRedisSupport.popReadyListBatch(2)).thenReturn(List.of(301L));

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(301L);
        inst.setTaskDefId(701L);
        inst.setStatus(TaskStatusEnum.RUNNING.getCode());
        when(scheduleTaskInstanceDao.selectByPrimaryKey(301L)).thenReturn(inst);

        scheduleExecuteService.pollAndExecute();

        verify(scheduleRedisSupport).popReadyListBatch(2);
        verify(scheduleStreamSupport, never()).readBatch();
    }

    @Test
    void consumeAndExecuteOne_listModeShouldRequeueWhenStillInit() {
        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(401L);
        inst.setStatus(TaskStatusEnum.INIT.getCode());
        when(scheduleTaskInstanceDao.selectByPrimaryKey(401L)).thenReturn(inst);
        when(scheduleTaskInstanceDao.casUpdateStatus(eq(401L), eq(TaskStatusEnum.READY.getCode()), eq(TaskStatusEnum.RUNNING.getCode()), any(), any()))
                .thenReturn(0);
        when(scheduleTaskInstanceDao.casUpdateStatus(eq(401L), eq(TaskStatusEnum.INIT.getCode()), eq(TaskStatusEnum.READY.getCode()), any(), isNull()))
                .thenReturn(0);

        scheduleExecuteService.consumeAndExecuteOne(401L);

        verify(scheduleRedisSupport).pushReadyList(401L);
    }
}
