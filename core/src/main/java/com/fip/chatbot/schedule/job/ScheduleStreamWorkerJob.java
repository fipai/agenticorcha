package com.fip.chatbot.schedule.job;

import com.fip.chatbot.schedule.config.ScheduleProperties;
import com.fip.chatbot.schedule.service.ScheduleExecuteService;
import jakarta.annotation.Resource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 阶段 C 触发器：轮询 {@link com.fip.chatbot.schedule.service.ScheduleExecuteService#pollAndExecute}，  
 * 内部为 {@code XREADGROUP} + CAS + 业务 + 终态 + {@code XACK}，见 {@link com.fip.chatbot.schedule.service.impl.ScheduleExecuteServiceImpl}。
 */
@Component
public class ScheduleStreamWorkerJob {

    @Resource
    private ScheduleExecuteService scheduleExecuteService;
    @Resource
    private ScheduleProperties scheduleProperties;

    @Scheduled(fixedDelayString = "${chatbot.schedule.worker-fixed-delay-ms:200}")
    public void poll() {
        if (!scheduleProperties.isEnabled()) {
            return;
        }
        scheduleExecuteService.pollAndExecute();
    }
}
