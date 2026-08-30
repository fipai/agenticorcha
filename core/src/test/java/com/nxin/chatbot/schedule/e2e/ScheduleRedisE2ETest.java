package com.nxin.chatbot.schedule.e2e;

import com.nxin.chatbot.schedule.config.ScheduleConstants;
import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.support.ScheduleRedisSupport;
import com.nxin.chatbot.schedule.support.ScheduleStreamSupport;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessagesSummary;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;

@Testcontainers
@SpringBootTest(
        classes = ScheduleRedisE2ETest.TestApp.class,
        properties = {
                "chatbot.schedule.enabled=true",
                "chatbot.schedule.worker-read-count=10",
                "chatbot.schedule.worker-block-ms=100"
        }
)
@SuppressWarnings("resource")
class ScheduleRedisE2ETest {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.2-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void registerRedis(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({ScheduleRedisSupport.class, ScheduleStreamSupport.class, ScheduleProperties.class})
    static class TestApp {
    }

    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private ScheduleRedisSupport scheduleRedisSupport;
    @Autowired
    private ScheduleStreamSupport scheduleStreamSupport;

    @BeforeEach
    void clean() {
        stringRedisTemplate.delete(ScheduleConstants.KEY_DELAYED);
        stringRedisTemplate.delete(ScheduleConstants.KEY_READY_STREAM);
        stringRedisTemplate.delete(ScheduleConstants.KEY_READY_LIST);
        stringRedisTemplate.delete(ScheduleConstants.KEY_DLQ_STREAM);
        scheduleStreamSupport.ensureConsumerGroup();
    }

    @Test
    void moveDueToReadyStream_shouldTransferFromZsetToStream() {
        long instanceId = 91001L;
        scheduleRedisSupport.zaddDelayed(instanceId, System.currentTimeMillis() - 1000);

        List<Long> moved = scheduleRedisSupport.moveDueToReadyStream(System.currentTimeMillis(), 10);

        Assertions.assertEquals(List.of(instanceId), moved);
        Double score = stringRedisTemplate.opsForZSet().score(ScheduleConstants.KEY_DELAYED, String.valueOf(instanceId));
        Assertions.assertNull(score);
        List<MapRecord<String, Object, Object>> records = stringRedisTemplate.opsForStream()
                .range(ScheduleConstants.KEY_READY_STREAM, org.springframework.data.domain.Range.unbounded());
        Assertions.assertFalse(records.isEmpty());
        Object v = records.get(0).getValue().get("taskInstanceId");
        Assertions.assertEquals(String.valueOf(instanceId), String.valueOf(v));
    }

    @Test
    void streamReadAndAck_shouldConsumeAndClearPending() {
        RecordId rid = stringRedisTemplate.opsForStream().add(
                ScheduleConstants.KEY_READY_STREAM,
                Map.of("taskInstanceId", "92001", "statusSeq", String.valueOf(System.currentTimeMillis()))
        );
        Assertions.assertNotNull(rid);

        List<MapRecord<String, String, String>> batch = scheduleStreamSupport.readBatch();
        Assertions.assertFalse(batch.isEmpty());
        MapRecord<String, String, String> r = batch.get(0);
        Assertions.assertEquals("92001", r.getValue().get("taskInstanceId"));
        scheduleStreamSupport.acknowledge(r);

        PendingMessagesSummary s = stringRedisTemplate.opsForStream()
                .pending(ScheduleConstants.KEY_READY_STREAM, ScheduleConstants.CONSUMER_GROUP);
        Assertions.assertTrue(s == null || s.getTotalPendingMessages() == 0);
    }

    @Test
    void moveDueToReadyList_shouldTransferFromZsetToList() {
        long instanceId = 93001L;
        scheduleRedisSupport.zaddDelayed(instanceId, System.currentTimeMillis() - 1000);

        List<Long> moved = scheduleRedisSupport.moveDueToReadyList(System.currentTimeMillis(), 10);

        Assertions.assertEquals(List.of(instanceId), moved);
        List<Long> batch = scheduleRedisSupport.popReadyListBatch(5);
        Assertions.assertEquals(List.of(instanceId), batch);
    }
}
