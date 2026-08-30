package com.nxin.chatbot.schedule.integration;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.job.DelayedScanJob;
import com.nxin.chatbot.schedule.service.impl.ScheduleDispatchServiceImpl;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest(classes = {
        ScheduleProperties.class,
        ScheduleDispatchServiceImpl.class,
        DelayedScanJob.class
})
class ScheduleDispatchIntegrationTest {

    @Autowired
    private DelayedScanJob delayedScanJob;
    @Autowired
    private ScheduleProperties scheduleProperties;

    @MockitoBean
    private ScheduleRedisSupport scheduleRedisSupport;
    @MockitoBean
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;

    @Test
    void delayedScanJob_shouldCallDispatchServiceChainWhenEnabled() {
        scheduleProperties.setEnabled(true);
        scheduleProperties.setDispatchBatchSize(3);
        when(scheduleRedisSupport.moveDueToReadyStream(anyLong(), eq(3))).thenReturn(List.of(11L, 22L));

        delayedScanJob.tick();

        verify(scheduleTaskInstanceDao).batchMarkReady(eq(List.of(11L, 22L)), any());
    }
}
