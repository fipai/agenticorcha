package com.nxin.chatbot.schedule.support;

import com.nxin.chatbot.schedule.config.ScheduleConstants;
import com.nxin.chatbot.schedule.config.ScheduleProperties;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Redis 侧调度原语：{@link #zaddDelayed} 对应「注册入时间索引」；{@link #moveDueToReadyStream} 为方案 §5.2 要求的<b>单脚本原子</b>迁移。
 * <p>
 * <b>LUA MUST</b>：同一 eval 内完成 {@code ZRANGEBYSCORE..ZREM} 与 {@code XADD}，禁止应用层先删 ZSet 再补 XADD（§2.2.2、§7.1 风险规避）。
 * </p>
 */
@Slf4j
@Component
public class ScheduleRedisSupport {

    /**
     * KEYS[1]=delayed、KEYS[2]=ready stream；ARGV[1]=nowMs、ARGV[2]=batch。成员为 taskInstanceId 字符串。
     */
    private static final String LUA_MOVE = """
            local delayed = KEYS[1]
            local stream = KEYS[2]
            local nowMs = ARGV[1]
            local batch = tonumber(ARGV[2])
            if batch == nil or batch < 1 then
              batch = 50
            end
            local members = redis.call('ZRANGEBYSCORE', delayed, '-inf', nowMs, 'LIMIT', 0, batch)
            if #members == 0 then
              return {}
            end
            local r = {}
            for i = 1, #members do
              local m = members[i]
              redis.call('ZREM', delayed, m)
              redis.call('XADD', stream, '*', 'taskInstanceId', m, 'statusSeq', nowMs, 'createdAt', nowMs)
              r[i] = m
            end
            return r
            """;

    /**
     * KEYS[1]=delayed、KEYS[2]=ready list；ARGV[1]=nowMs、ARGV[2]=batch。成员为 taskInstanceId 字符串。
     */
    private static final String LUA_MOVE_LIST = """
            local delayed = KEYS[1]
            local readyList = KEYS[2]
            local nowMs = ARGV[1]
            local batch = tonumber(ARGV[2])
            if batch == nil or batch < 1 then
              batch = 50
            end
            local members = redis.call('ZRANGEBYSCORE', delayed, '-inf', nowMs, 'LIMIT', 0, batch)
            if #members == 0 then
              return {}
            end
            local r = {}
            for i = 1, #members do
              local m = members[i]
              redis.call('ZREM', delayed, m)
              redis.call('RPUSH', readyList, m)
              r[i] = m
            end
            return r
            """;

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private ScheduleProperties scheduleProperties;

    @SuppressWarnings("rawtypes")
    private final DefaultRedisScript<List> moveScript = buildMoveScript();
    @SuppressWarnings("rawtypes")
    private final DefaultRedisScript<List> moveListScript = buildMoveListScript();

    @SuppressWarnings("rawtypes")
    private static DefaultRedisScript<List> buildMoveScript() {
        DefaultRedisScript<List> s = new DefaultRedisScript<>();
        s.setScriptText(LUA_MOVE);
        s.setResultType(List.class);
        return s;
    }

    @SuppressWarnings("rawtypes")
    private static DefaultRedisScript<List> buildMoveListScript() {
        DefaultRedisScript<List> s = new DefaultRedisScript<>();
        s.setScriptText(LUA_MOVE_LIST);
        s.setResultType(List.class);
        return s;
    }

    /**
     * 阶段 A/D：member=实例 ID 字符串，score=计划触发时间（毫秒时间戳），与方案 §4.1 一致。
     */
    public void zaddDelayed(long instanceId, long scoreMillis) {
        ZSetOperations<String, String> z = stringRedisTemplate.opsForZSet();
        z.add(ScheduleConstants.KEY_DELAYED, String.valueOf(instanceId), (double) scoreMillis);
    }

    /**
     * 取消/删任务时从 ZSet 移除未触发实例时调用（与 §4 竞态配合；完整 API 与生命周期能力见方案 §11）。
     */
    public void zremDelayed(long instanceId) {
        stringRedisTemplate.opsForZSet().remove(ScheduleConstants.KEY_DELAYED, String.valueOf(instanceId));
    }

    /**
     * 阶段 B：单脚本内 ZREM + XADD，返回本批已入队的实例 ID 列表。
     */
    public List<Long> moveDueToReadyStream(long nowMs, int batchSize) {
        if (scheduleProperties.isListReadyQueueMode()) {
            return moveDueToReadyList(nowMs, batchSize);
        }
        List<?> raw = stringRedisTemplate.execute(moveScript, List.of(ScheduleConstants.KEY_DELAYED, ScheduleConstants.KEY_READY_STREAM),
                String.valueOf(nowMs), String.valueOf(batchSize));
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        return raw.stream().map(o -> Long.parseLong(String.valueOf(o))).collect(Collectors.toList());
    }

    /**
     * Redis 3.2 兼容模式：单脚本内 ZREM + RPUSH。
     */
    public List<Long> moveDueToReadyList(long nowMs, int batchSize) {
        List<?> raw = stringRedisTemplate.execute(moveListScript, List.of(ScheduleConstants.KEY_DELAYED, ScheduleConstants.KEY_READY_LIST),
                String.valueOf(nowMs), String.valueOf(batchSize));
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        return raw.stream().map(o -> Long.parseLong(String.valueOf(o))).collect(Collectors.toList());
    }

    public void pushReadyList(long instanceId) {
        stringRedisTemplate.opsForList().rightPush(ScheduleConstants.KEY_READY_LIST, String.valueOf(instanceId));
    }

    public List<Long> popReadyListBatch(int maxCount) {
        int count = Math.max(1, maxCount);
        List<Long> ids = new java.util.ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String v = stringRedisTemplate.opsForList().leftPop(ScheduleConstants.KEY_READY_LIST);
            if (v == null) {
                break;
            }
            try {
                ids.add(Long.parseLong(v));
            } catch (RuntimeException e) {
                log.warn("invalid ready list taskInstanceId={}", v);
            }
        }
        return ids;
    }

    /**
     * 进入死信队列，便于人工巡检与后续重放。
     */
    public void addToDlq(long taskInstanceId, String reason, long deliveryCount) {
        stringRedisTemplate.opsForStream().add(ScheduleConstants.KEY_DLQ_STREAM, Map.of(
                "taskInstanceId", String.valueOf(taskInstanceId),
                "reason", reason == null ? "" : reason,
                "deliveryCount", String.valueOf(deliveryCount),
                "lastErrorAt", String.valueOf(System.currentTimeMillis())
        ));
    }
}
