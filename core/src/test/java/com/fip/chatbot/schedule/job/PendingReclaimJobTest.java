package com.nxin.chatbot.schedule.job;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.service.ScheduleExecuteService;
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

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PendingReclaimJobTest {

    @Mock
    private ScheduleProperties scheduleProperties;
    @Mock
    private ScheduleStreamSupport scheduleStreamSupport;
    @Mock
    private ScheduleExecuteService scheduleExecuteService;
    @Mock
    private ScheduleRedisSupport scheduleRedisSupport;

    @InjectMocks
    private PendingReclaimJob pendingReclaimJob;

    @Test
    void tick_shouldSkipWhenDisabled() {
        when(scheduleProperties.isEnabled()).thenReturn(false);

        pendingReclaimJob.tick();

        verifyNoInteractions(scheduleStreamSupport, scheduleExecuteService, scheduleRedisSupport);
    }

    @Test
    void tick_shouldSendToDlqAndAckWhenDeliveryExceeded() {
        when(scheduleProperties.isEnabled()).thenReturn(true);
        when(scheduleProperties.getMinIdleTimeMs()).thenReturn(60000L);
        when(scheduleProperties.getClaimBatchSize()).thenReturn(10);
        when(scheduleProperties.getMaxDeliveryCount()).thenReturn(3);

        @SuppressWarnings("unchecked")
        MapRecord<String, String, String> record = mock(MapRecord.class);
        when(record.getId()).thenReturn(RecordId.of("1-1"));
        when(record.getValue()).thenReturn(Map.of("taskInstanceId", "99"));
        when(scheduleStreamSupport.reclaimPending(60000L, 10)).thenReturn(List.of(record));
        when(scheduleStreamSupport.getDeliveryCount(RecordId.of("1-1"))).thenReturn(4L);

        pendingReclaimJob.tick();

        verify(scheduleRedisSupport).addToDlq(99L, "delivery_exceeded", 4L);
        verify(scheduleStreamSupport).acknowledge(record);
        verify(scheduleExecuteService, never()).consumeAndExecuteOne(any());
    }

    @Test
    void tick_shouldExecuteWhenDeliveryWithinLimit() {
        when(scheduleProperties.isEnabled()).thenReturn(true);
        when(scheduleProperties.getMinIdleTimeMs()).thenReturn(60000L);
        when(scheduleProperties.getClaimBatchSize()).thenReturn(10);
        when(scheduleProperties.getMaxDeliveryCount()).thenReturn(5);

        @SuppressWarnings("unchecked")
        MapRecord<String, String, String> record = mock(MapRecord.class);
        when(record.getId()).thenReturn(RecordId.of("2-1"));
        when(record.getValue()).thenReturn(Map.of("taskInstanceId", "100"));
        when(scheduleStreamSupport.reclaimPending(60000L, 10)).thenReturn(List.of(record));
        when(scheduleStreamSupport.getDeliveryCount(RecordId.of("2-1"))).thenReturn(2L);

        pendingReclaimJob.tick();

        verify(scheduleExecuteService).consumeAndExecuteOne(record);
        verify(scheduleRedisSupport, never()).addToDlq(anyLong(), eq("delivery_exceeded"), anyLong());
    }
}
