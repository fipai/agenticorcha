package com.nxin.chatbot.digital.sse;

import com.nxin.chatbot.common.constants.RedisConstants;
import jakarta.annotation.Resource;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SSE 连接注册中心：本机 Map + Redis Pub/Sub 跨实例推送（对齐 {@link com.nxin.chatbot.sse.service.impl.SsePushServiceImpl}）。
 */
@Component
public class SseEmitterRegistry {

    private static final Logger logger = LoggerFactory.getLogger(SseEmitterRegistry.class);

    private final ConcurrentHashMap<Long, SseEmitter> emitters = new ConcurrentHashMap<>();

    /** topicKey → Redisson listenerId */
    private final ConcurrentHashMap<String, Integer> topicListenerIds = new ConcurrentHashMap<>();

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private ProcessDescSseListener processDescSseListener;

    /**
     * 注册（或覆盖）emitter，并订阅对应 Redis topic。
     *
     * @param functionId 技能 ID
     * @return 已注册的 SseEmitter，超时 10 分钟
     */
    public SseEmitter register(Long functionId) {
        String topicKey = RedisConstants.getProcessDescSseTopicKey(functionId);

        SseEmitter old = emitters.remove(functionId);
        if (old != null) {
            try {
                old.complete();
            } catch (RuntimeException ignored) {
                // 旧连接关闭回调会清理 listener，随后为新连接重新订阅
            }
        }

        SseEmitter emitter = new SseEmitter(10 * 60_000L);
        emitters.put(functionId, emitter);
        emitter.onCompletion(() -> cleanupConnection(functionId, topicKey));
        emitter.onTimeout(() -> cleanupConnection(functionId, topicKey));
        emitter.onError(e -> cleanupConnection(functionId, topicKey));

        subscribeTopicIfNeeded(topicKey);
        return emitter;
    }

    /**
     * 优先本机直连推送；本机无连接时发布 Redis，由持有连接的实例消费。
     */
    public void publishAndComplete(Long functionId, String eventName, String dataJson) {
        SseEmitter.SseEventBuilder event = SseEmitter.event().name(eventName).data(dataJson);
        if (sendAndCompleteLocal(functionId, event)) {
            return;
        }
        ProcessDescSseEvent message = new ProcessDescSseEvent();
        message.setFunctionId(functionId);
        message.setEventName(eventName);
        message.setData(dataJson);
        String topicKey = RedisConstants.getProcessDescSseTopicKey(functionId);
        redissonClient.getTopic(topicKey).publish(message);
        logger.info("[process-desc-sse] redis publish topic={}, functionId={}", topicKey, functionId);
    }

    /**
     * Redis 订阅回调：仅向本机 emitter 推送，不再二次发布。
     */
    public void dispatchFromRedis(ProcessDescSseEvent event) {
        if (event == null || event.getFunctionId() == null) {
            return;
        }
        SseEmitter.SseEventBuilder builder = SseEmitter.event()
            .name(event.getEventName() != null ? event.getEventName() : "result")
            .data(event.getData());
        sendAndCompleteLocal(event.getFunctionId(), builder);
    }

    private boolean sendAndCompleteLocal(Long functionId, SseEmitter.SseEventBuilder event) {
        SseEmitter emitter = emitters.remove(functionId);
        if (emitter == null) {
            return false;
        }
        try {
            emitter.send(event);
            emitter.complete();
            return true;
        } catch (IOException e) {
            logger.info("[process-desc-sse] local send failed functionId={}", functionId);
            try {
                emitter.completeWithError(e);
            } catch (RuntimeException ignored) {
                // no-op
            }
            return false;
        }
    }

    private void subscribeTopicIfNeeded(String topicKey) {
        RTopic topic = redissonClient.getTopic(topicKey);
        if (topic.countListeners() == 0) {
            int listenerId = topic.addListener(ProcessDescSseEvent.class, processDescSseListener);
            topicListenerIds.put(topicKey, listenerId);
            logger.info("[process-desc-sse] subscribed topic={}", topicKey);
        }
    }

    private void cleanupConnection(Long functionId, String topicKey) {
        emitters.remove(functionId);
        Integer listenerId = topicListenerIds.remove(topicKey);
        if (listenerId != null) {
            redissonClient.getTopic(topicKey).removeListener(listenerId);
            logger.info("[process-desc-sse] unsubscribed topic={}, functionId={}", topicKey, functionId);
        }
    }
}
