package com.nxin.chatbot.schedule.job;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.service.ScheduleExecuteService;
import jakarta.annotation.Resource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 阶段 C 触发器：轮询 {@link com.nxin.chatbot.schedule.service.ScheduleExecuteService#pollAndExecute}，  
 * 内部为 {@code XREADGROUP} + CAS + 业务 + 终态 + {@code XACK}，见 {@link com.nxin.chatbot.schedule.service.impl.ScheduleExecuteServiceImpl}。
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
