package com.fip.chatbot.schedule.integration;

import com.fip.chatbot.schedule.config.ScheduleProperties;
import com.fip.chatbot.schedule.dao.ScheduleTaskDefDao;
import com.fip.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.fip.chatbot.schedule.job.ScheduleStreamWorkerJob;
import com.fip.chatbot.schedule.service.CompanyTaskSyncService;
import com.fip.chatbot.schedule.service.ExecutionChannelService;
import com.fip.chatbot.schedule.service.ScheduleTaskService;
import com.fip.chatbot.schedule.service.impl.ScheduleExecuteServiceImpl;
import com.fip.chatbot.schedule.support.ScheduleRedisSupport;
import com.fip.chatbot.schedule.support.ScheduleStreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.*;

@SpringBootTest(classes = {
        ScheduleProperties.class,
        ScheduleExecuteServiceImpl.class,
        ScheduleStreamWorkerJob.class
})
class ScheduleWorkerIntegrationTest {

    @Autowired
    private ScheduleStreamWorkerJob scheduleStreamWorkerJob;
    @Autowired
    private ScheduleProperties scheduleProperties;

    @MockitoBean
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @MockitoBean
    private ScheduleTaskDefDao scheduleTaskDefDao;
    @MockitoBean
    private ExecutionChannelService executionChannelService;
    @MockitoBean
    private CompanyTaskSyncService companyTaskSyncService;
    @MockitoBean
    private ScheduleStreamSupport scheduleStreamSupport;
    @MockitoBean
    private ScheduleTaskService scheduleTaskService;
    @MockitoBean
    private ScheduleRedisSupport scheduleRedisSupport;

    @Test
    void streamWorkerJob_shouldCallExecuteServicePollAndAckInvalidMessage() {
        scheduleProperties.setEnabled(true);
        @SuppressWarnings("unchecked")
        MapRecord<String, String, String> record = mock(MapRecord.class);
        when(record.getId()).thenReturn(RecordId.of("9-1"));
        when(record.getValue()).thenReturn(Map.of()); // no taskInstanceId -> should ack
        when(scheduleStreamSupport.readBatch()).thenReturn(List.of(record));

        scheduleStreamWorkerJob.poll();

        verify(scheduleStreamSupport).readBatch();
        verify(scheduleStreamSupport).acknowledge(record);
    }
}
