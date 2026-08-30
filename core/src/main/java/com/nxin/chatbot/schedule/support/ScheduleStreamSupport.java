package com.nxin.chatbot.schedule.support;

import com.nxin.chatbot.schedule.config.ScheduleConstants;
import com.nxin.chatbot.schedule.config.ScheduleProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.PendingMessagesSummary;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * 方案 {@code chatbot:schedule:ready:stream} + 消费组 {@link com.nxin.chatbot.schedule.config.ScheduleConstants#CONSUMER_GROUP}。
 * <p>
 * <b>启动</b>：{@code XGROUP CREATE ... MKSTREAM}（由 Spring 封装）确保组存在。  
 * <b>读</b>：{@code XREADGROUP} 阻塞拉取，消费者名为进程级唯一。  
 * <b>确认</b>：仅在业务与 DB 终态可闭环后 {@code XACK}，语义见 {@link com.nxin.chatbot.schedule.service.impl.ScheduleExecuteServiceImpl}。
 * </p>
 */
@Slf4j
@Component
public class ScheduleStreamSupport {

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private ScheduleProperties scheduleProperties;

    private String consumerName;

    @PostConstruct
    public void createConsumerName() {
        String host = "unknown";
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
        }
        this.consumerName = (host + "-" + UUID.randomUUID()).replaceAll("[^a-zA-Z0-9.-]", "_");
    }

    @PostConstruct
    public void ensureConsumerGroup() {
        if (scheduleProperties.isListReadyQueueMode()) {
            log.info("schedule stream: skip consumer group init in list mode");
            return;
        }
        try {
            // Spring Data Redis：createGroup(key, readOffset, groupName)
            stringRedisTemplate.opsForStream()
                    .createGroup(ScheduleConstants.KEY_READY_STREAM, ReadOffset.from("0-0"), ScheduleConstants.CONSUMER_GROUP);
            log.info("schedule stream: created consumer group {} on {}", ScheduleConstants.CONSUMER_GROUP, ScheduleConstants.KEY_READY_STREAM);
        } catch (RuntimeException e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (m.contains("BUSYGROUP") || m.contains("already exists")) {
                log.info("schedule stream: consumer group {} already exists", ScheduleConstants.CONSUMER_GROUP);
            } else {
                log.warn("schedule stream: xgroup create failed: {}", m);
            }
        }
    }

    public String getConsumerName() {
        return consumerName;
    }

    /**
     * 自「上次已确认」起拉取；PEL 中悬窗消息需结合 {@link #logPendingIfAny} 与方案中的 XCLAIM 作业（未全量实现）。
     */
    @SuppressWarnings("unchecked")
    public List<MapRecord<String, String, String>> readBatch() {
        if (!scheduleProperties.isEnabled() || scheduleProperties.isListReadyQueueMode()) {
            return Collections.emptyList();
        }
        int count = Math.max(1, scheduleProperties.getWorkerReadCount());
        long block = Math.max(1L, scheduleProperties.getWorkerBlockMs());
        StreamReadOptions readOptions = StreamReadOptions.empty().count(count).block(Duration.ofMillis(block));
        List<MapRecord<String, String, String>> r = (List<MapRecord<String, String, String>>) (List<?>) stringRedisTemplate.opsForStream()
                .read(Consumer.from(ScheduleConstants.CONSUMER_GROUP, consumerName),
                        readOptions,
                        StreamOffset.create(ScheduleConstants.KEY_READY_STREAM, ReadOffset.lastConsumed()));
        return r == null ? Collections.emptyList() : r;
    }

    /**
     * 对<b>本消费组内</b>已处理完毕的消息去 PEL 确认，不等同于业务 SUCCESS（见 §1.2 术语约束）。
     */
    public void acknowledge(MapRecord<String, String, String> record) {
        if (record == null || scheduleProperties.isListReadyQueueMode()) {
            return;
        }
        stringRedisTemplate.opsForStream().acknowledge(ScheduleConstants.KEY_READY_STREAM,
                ScheduleConstants.CONSUMER_GROUP, record.getId());
    }

    /**
     * 拉取本消费组 PEL 中超过 minIdle 的消息并转移给当前消费者。
     */
    @SuppressWarnings("unchecked")
    public List<MapRecord<String, String, String>> reclaimPending(long minIdleMs, int batchSize) {
        if (!scheduleProperties.isEnabled() || scheduleProperties.isListReadyQueueMode()) {
            return Collections.emptyList();
        }
        try {
            PendingMessages pending = stringRedisTemplate.opsForStream().pending(
                    ScheduleConstants.KEY_READY_STREAM,
                    ScheduleConstants.CONSUMER_GROUP,
                    org.springframework.data.domain.Range.unbounded(),
                    Math.max(1L, batchSize)
            );
            if (pending == null) {
                return Collections.emptyList();
            }
            List<RecordId> ids = new ArrayList<>();
            for (PendingMessage p : pending) {
                if (p.getElapsedTimeSinceLastDelivery().toMillis() >= Math.max(1L, minIdleMs)) {
                    ids.add(p.getId());
                }
            }
            if (ids.isEmpty()) {
                return Collections.emptyList();
            }
            List<MapRecord<String, String, String>> claimed =
                    (List<MapRecord<String, String, String>>) (List<?>) stringRedisTemplate.opsForStream().claim(
                            ScheduleConstants.KEY_READY_STREAM,
                            ScheduleConstants.CONSUMER_GROUP,
                            consumerName,
                            Duration.ofMillis(Math.max(1L, minIdleMs)),
                            ids.toArray(new RecordId[0])
                    );
            return claimed == null ? Collections.emptyList() : claimed;
        } catch (RuntimeException e) {
            log.warn("reclaim pending failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 获取某条消息在消费组中的投递次数。
     */
    public long getDeliveryCount(RecordId recordId) {
        if (recordId == null || scheduleProperties.isListReadyQueueMode()) {
            return 1L;
        }
        try {
            PendingMessages pending = stringRedisTemplate.opsForStream().pending(
                    ScheduleConstants.KEY_READY_STREAM,
                    Consumer.from(ScheduleConstants.CONSUMER_GROUP, consumerName),
                    org.springframework.data.domain.Range.closed(recordId, recordId),
                    1L
            );
            if (pending != null) {
                for (PendingMessage p : pending) {
                    if (recordId.equals(p.getId())) {
                        return p.getTotalDeliveryCount();
                    }
                }
            }
        } catch (RuntimeException e) {
            log.trace("getDeliveryCount failed: {}", e.getMessage());
        }
        return 1L;
    }

    public void logPendingIfAny() {
        if (!scheduleProperties.isEnabled() || scheduleProperties.isListReadyQueueMode()) {
            return;
        }
        try {
            PendingMessagesSummary s = stringRedisTemplate.opsForStream()
                    .pending(ScheduleConstants.KEY_READY_STREAM, ScheduleConstants.CONSUMER_GROUP);
            if (s != null && s.getTotalPendingMessages() > 0) {
                log.debug("schedule stream: pending count={} consumers={}", s.getTotalPendingMessages(), s.getPendingMessagesPerConsumer());
            }
        } catch (RuntimeException e) {
            log.trace("pending summary: {}", e.getMessage());
        }
    }
}
