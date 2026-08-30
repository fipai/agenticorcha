package com.nxin.chatbot.schedule.job;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.service.ScheduleDispatchService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 阶段 B 触发器：按固定间隔调用 {@link com.nxin.chatbot.schedule.service.ScheduleDispatchService#dispatchDueTasks}。  
 * 与 {@code chatbot.schedule.enabled} 联动；批大小见 {@link com.nxin.chatbot.schedule.config.ScheduleProperties#getDispatchBatchSize}。
 */
@Slf4j
@Component
public class DelayedScanJob {

    @Resource
    private ScheduleDispatchService scheduleDispatchService;
    @Resource
    private ScheduleProperties scheduleProperties;

    @Scheduled(fixedDelayString = "${chatbot.schedule.dispatch-fixed-delay-ms:500}")
    public void tick() {
        if (!scheduleProperties.isEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        int batch = Math.max(1, scheduleProperties.getDispatchBatchSize());
        try {
            scheduleDispatchService.dispatchDueTasks(now, batch);
        } catch (RuntimeException e) {
            log.error("DelayedScanJob error: {}", e.getMessage(), e);
        }
    }
}
