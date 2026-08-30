package com.nxin.chatbot.schedule.job;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RunningRecoverJobTest {

    @Mock
    private ScheduleProperties scheduleProperties;
    @Mock
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Mock
    private ScheduleRedisSupport scheduleRedisSupport;

    @InjectMocks
    private RunningRecoverJob runningRecoverJob;

    @Test
    void tick_shouldSkipWhenDisabled() {
        when(scheduleProperties.isEnabled()).thenReturn(false);

        runningRecoverJob.tick();

        verifyNoInteractions(scheduleTaskInstanceDao, scheduleRedisSupport);
    }

    @Test
    void tick_shouldMarkFailedAndSendDlqWhenTimeoutFound() {
        when(scheduleProperties.isEnabled()).thenReturn(true);
        when(scheduleProperties.getRunningTimeoutMs()).thenReturn(300000L);

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(123L);
        when(scheduleTaskInstanceDao.listRunningTimeout(any(), eq(100))).thenReturn(List.of(inst));
        when(scheduleTaskInstanceDao.markFailed(eq(123L), eq("RUNNING_TIMEOUT"), eq("RUNNING timeout recovered"), eq(300000L), any()))
                .thenReturn(1);

        runningRecoverJob.tick();

        verify(scheduleTaskInstanceDao).markFailed(eq(123L), eq("RUNNING_TIMEOUT"), eq("RUNNING timeout recovered"), eq(300000L), any());
        verify(scheduleRedisSupport).addToDlq(123L, "running_timeout", 0L);
    }
}
