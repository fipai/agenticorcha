package com.nxin.chatbot.schedule.job;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;

/**
 * RUNNING 超时恢复：将长时间 RUNNING 的实例回写 FAILED，并进入 DLQ。
 */
@Slf4j
@Component
public class RunningRecoverJob {

    @Resource
    private ScheduleProperties scheduleProperties;
    @Resource
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Resource
    private ScheduleRedisSupport scheduleRedisSupport;

    @Scheduled(fixedDelayString = "${chatbot.schedule.running-recover-interval-ms:10000}")
    public void tick() {
        if (!scheduleProperties.isEnabled()) {
            return;
        }
        long timeoutMs = Math.max(1000L, scheduleProperties.getRunningTimeoutMs());
        Date before = new Date(System.currentTimeMillis() - timeoutMs);
        List<ScheduleTaskInstance> list = scheduleTaskInstanceDao.listRunningTimeout(before, 100);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (ScheduleTaskInstance inst : list) {
            try {
                int n = scheduleTaskInstanceDao.markFailed(
                        inst.getId(),
                        "RUNNING_TIMEOUT",
                        "RUNNING timeout recovered",
                        timeoutMs,
                        new Date()
                );
                if (n > 0) {
                    scheduleRedisSupport.addToDlq(inst.getId(), "running_timeout", 0L);
                    log.warn("running timeout recovered taskInstanceId={}", inst.getId());
                }
            } catch (RuntimeException e) {
                log.error("running recover failed taskInstanceId={} : {}", inst.getId(), e.getMessage(), e);
            }
        }
    }
}
