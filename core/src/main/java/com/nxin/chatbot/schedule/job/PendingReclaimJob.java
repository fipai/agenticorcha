package com.nxin.chatbot.schedule.job;

import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.service.ScheduleExecuteService;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import com.nxin.chatbot.schedule.support.ScheduleStreamSupport;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * PEL 回收：认领超时未确认消息并重新进入执行闭环。
 */
@Slf4j
@Component
public class PendingReclaimJob {

    @Resource
    private ScheduleProperties scheduleProperties;
    @Resource
    private ScheduleStreamSupport scheduleStreamSupport;
    @Resource
    private ScheduleExecuteService scheduleExecuteService;
    @Resource
    private ScheduleRedisSupport scheduleRedisSupport;

    @Scheduled(fixedDelayString = "${chatbot.schedule.pending-scan-interval-ms:5000}")
    public void tick() {
        if (!scheduleProperties.isEnabled()) {
            return;
        }
        if (scheduleProperties.isListReadyQueueMode()) {
            return;
        }
        long t0 = System.currentTimeMillis();
        List<MapRecord<String, String, String>> records = scheduleStreamSupport.reclaimPending(
                Math.max(1L, scheduleProperties.getMinIdleTimeMs()),
                Math.max(1, scheduleProperties.getClaimBatchSize())
        );
        if (records.isEmpty()) {
            return;
        }
        int reclaimed = records.size();
        int exceeded = 0;
        int dlq = 0;
        int executed = 0;
        int errors = 0;
        for (MapRecord<String, String, String> record : records) {
            try {
                long delivery = scheduleStreamSupport.getDeliveryCount(record.getId());
                if (delivery > Math.max(1, scheduleProperties.getMaxDeliveryCount())) {
                    exceeded++;
                    Long instanceId = parseInstanceId(record);
                    if (instanceId != null) {
                        scheduleRedisSupport.addToDlq(instanceId, "delivery_exceeded", delivery);
                        dlq++;
                    }
                    scheduleStreamSupport.acknowledge(record);
                    continue;
                }
                scheduleExecuteService.consumeAndExecuteOne(record);
                executed++;
            } catch (RuntimeException e) {
                errors++;
                log.error("pending reclaim consume failed recordId={} : {}", record.getId(), e.getMessage(), e);
            }
        }
        log.info("pending reclaim metrics reclaimed={} exceeded={} dlq={} executed={} errors={} costMs={}",
                reclaimed, exceeded, dlq, executed, errors, System.currentTimeMillis() - t0);
    }

    private static Long parseInstanceId(MapRecord<String, String, String> record) {
        if (record == null || record.getValue() == null) {
            return null;
        }
        String v = record.getValue().get("taskInstanceId");
        if (v == null) {
            return null;
        }
        try {
            return Long.parseLong(v);
        } catch (RuntimeException ignore) {
            return null;
        }
    }
}
