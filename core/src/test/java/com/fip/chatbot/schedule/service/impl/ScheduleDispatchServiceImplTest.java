package com.nxin.chatbot.schedule.service.impl;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleDispatchServiceImplTest {

    @Mock
    private ScheduleRedisSupport scheduleRedisSupport;
    @Mock
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Mock
    private ScheduleProperties scheduleProperties;

    @InjectMocks
    private ScheduleDispatchServiceImpl dispatchService;

    @Test
    void dispatchDueTasks_shouldSkipWhenDisabled() {
        when(scheduleProperties.isEnabled()).thenReturn(false);

        List<Long> result = dispatchService.dispatchDueTasks(System.currentTimeMillis(), 50);

        Assertions.assertTrue(result.isEmpty());
        verify(scheduleRedisSupport, never()).moveDueToReadyStream(anyLong(), anyInt());
    }

    @Test
    void dispatchDueTasks_shouldMarkReadyAfterLuaMoved() {
        when(scheduleProperties.isEnabled()).thenReturn(true);
        when(scheduleRedisSupport.moveDueToReadyStream(anyLong(), eq(100))).thenReturn(List.of(1L, 2L, 3L));

        List<Long> result = dispatchService.dispatchDueTasks(System.currentTimeMillis(), 100);

        Assertions.assertEquals(3, result.size());
        verify(scheduleTaskInstanceDao).batchMarkReady(eq(List.of(1L, 2L, 3L)), any());
    }
}
