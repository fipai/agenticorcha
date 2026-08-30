package com.nxin.chatbot.schedule.job;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.dao.ScheduleOutboxDao;
import com.nxin.chatbot.schedule.domain.ScheduleCompanySyncOutbox;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;

/**
 * 补偿：重试 Outbox（对端 HTTP 在后续联调中接入，此处只占位）
 */
@Slf4j
@Component
public class OutboxReplayJob {

    @Resource
    private ScheduleOutboxDao scheduleOutboxDao;
    @Resource
    private ScheduleProperties scheduleProperties;

    @Scheduled(fixedDelayString = "${chatbot.schedule.outbox-fixed-delay-ms:10000}")
    public void tick() {
        if (!scheduleProperties.isEnabled()) {
            return;
        }
        if (!scheduleProperties.isCompanySyncClientEnabled()) {
            // 保留入口但默认关闭真实同步分支，避免占位逻辑触发失败重试噪音
            return;
        }
        List<ScheduleCompanySyncOutbox> list = scheduleOutboxDao.listRetryable(
                Math.max(1, scheduleProperties.getOutboxReplayBatchSize()));
        if (list == null || list.isEmpty()) {
            return;
        }
        for (ScheduleCompanySyncOutbox o : list) {
            try {
                // 预留：此处对接公司任务 HTTP，同步成功即标记成功；失败则累计 retry_count。
                replayOne(o);
                scheduleOutboxDao.markSuccess(o.getId(), new Date());
            } catch (RuntimeException e) {
                scheduleOutboxDao.markRetryFailed(o.getId(), shortErr(e.getMessage()), new Date());
                log.warn("outbox replay failed id={} op={} instanceId={} err={}",
                        o.getId(), o.getOpType(), o.getTaskInstanceId(), e.getMessage());
            }
        }
    }

    private static void replayOne(ScheduleCompanySyncOutbox o) {
        if (o == null) {
            throw new IllegalArgumentException("outbox is null");
        }
        if (o.getTaskInstanceId() == null || o.getOpType() == null || o.getOpType().isBlank()) {
            throw new IllegalArgumentException("outbox payload invalid");
        }
        throw new UnsupportedOperationException("公司任务同步 HTTP 未接入");
    }

    private static String shortErr(String msg) {
        if (msg == null) {
            return "unknown";
        }
        return msg.length() > 500 ? msg.substring(0, 500) : msg;
    }
}
