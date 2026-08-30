package com.nxin.chatbot.schedule.job;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleOutboxDao;
import com.nxin.chatbot.schedule.domain.ScheduleCompanySyncOutbox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxReplayJobTest {

    @Mock
    private ScheduleOutboxDao scheduleOutboxDao;
    @Mock
    private ScheduleProperties scheduleProperties;

    @InjectMocks
    private OutboxReplayJob outboxReplayJob;

    @Test
    void tick_shouldSkipWhenSyncClientDisabled() {
        when(scheduleProperties.isEnabled()).thenReturn(true);
        when(scheduleProperties.isCompanySyncClientEnabled()).thenReturn(false);

        outboxReplayJob.tick();

        verify(scheduleOutboxDao, never()).listRetryable(anyInt());
    }

    @Test
    void tick_shouldMarkRetryFailedWhenReplayThrows() {
        when(scheduleProperties.isEnabled()).thenReturn(true);
        when(scheduleProperties.isCompanySyncClientEnabled()).thenReturn(true);
        when(scheduleProperties.getOutboxReplayBatchSize()).thenReturn(20);

        ScheduleCompanySyncOutbox outbox = new ScheduleCompanySyncOutbox();
        outbox.setId(1L);
        outbox.setTaskInstanceId(101L);
        outbox.setOpType("CREATE");
        when(scheduleOutboxDao.listRetryable(20)).thenReturn(List.of(outbox));

        outboxReplayJob.tick();

        verify(scheduleOutboxDao).markRetryFailed(eq(1L), any(), any());
        verify(scheduleOutboxDao, never()).markSuccess(eq(1L), any());
    }
}
