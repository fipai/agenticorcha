package com.nxin.chatbot.sse.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.entity.PublishDTO;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.api.listener.MessageListener;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;

/**
 * SSE 连接与监听的通用 Hub，统一 chat/bypass 等通道的连接管理逻辑。
 */
@Slf4j
@Component
public class SseEmitterHub {

    public SseEmitter connect(WebhookVo params,
                              String channelPrefix,
                              Map<String, SseEmitter> emitters,
                              Map<String, Integer> listenerIds,
                              MessageListener<PublishDTO> listener,
                              RedissonClient redissonClient) {
        String targetId = params.getQuestionId();
        String channelKey = channelPrefix + targetId;
        if (emitters.containsKey(targetId)) {
            SseEmitter emitter = emitters.remove(targetId);
            try {
                log.info("target={} old sse replaced", targetId);
            } finally {
                emitter.complete();
            }
        }
        SseEmitter sseEmitter = new SseEmitter(SseConfig.TIMEOUT_2H);
        sseEmitter.onCompletion(completionCallBack(targetId, channelPrefix, emitters, listenerIds, redissonClient));
        sseEmitter.onError(errorCallBack(targetId, channelPrefix, emitters, listenerIds, redissonClient));
        sseEmitter.onTimeout(timeoutCallBack(targetId, channelPrefix, emitters, listenerIds, redissonClient));
        emitters.put(targetId, sseEmitter);

        RTopic topic = redissonClient.getTopic(channelKey);
        if (topic.countListeners() == 0) {
            int listenerId = topic.addListener(PublishDTO.class, listener);
            listenerIds.put(channelKey, listenerId);
        }
        ChatChannelEvent startEvent = ChatChannelEvent.getStartEvent(
                CallbackType.START.getCode(), params.getQuestionId(), params.getConversationId());
        try {
            sseEmitter.send(JSONObject.toJSONString(startEvent));
        } catch (IOException e) {
            log.error("[SSE Hub] send start failed targetId={} err={}", params.getQuestionId(), e.getMessage());
        }
        log.info("[SSE Hub] connected target={} channelKey={}", targetId, channelKey);
        return sseEmitter;
    }

    private Runnable completionCallBack(String targetId,
                                        String channelPrefix,
                                        Map<String, SseEmitter> emitters,
                                        Map<String, Integer> listenerIds,
                                        RedissonClient redissonClient) {
        return () -> cleanup("completion", targetId, channelPrefix, emitters, listenerIds, redissonClient);
    }

    private Runnable timeoutCallBack(String targetId,
                                     String channelPrefix,
                                     Map<String, SseEmitter> emitters,
                                     Map<String, Integer> listenerIds,
                                     RedissonClient redissonClient) {
        return () -> cleanup("timeout", targetId, channelPrefix, emitters, listenerIds, redissonClient);
    }

    private Consumer<Throwable> errorCallBack(String targetId,
                                              String channelPrefix,
                                              Map<String, SseEmitter> emitters,
                                              Map<String, Integer> listenerIds,
                                              RedissonClient redissonClient) {
        return throwable -> cleanup("error", targetId, channelPrefix, emitters, listenerIds, redissonClient);
    }

    private void cleanup(String reason,
                         String targetId,
                         String channelPrefix,
                         Map<String, SseEmitter> emitters,
                         Map<String, Integer> listenerIds,
                         RedissonClient redissonClient) {
        String channelKey = channelPrefix + targetId;
        Integer listenerId = listenerIds.remove(channelKey);
        if (listenerId != null) {
            redissonClient.getTopic(channelKey).removeListener(listenerId);
        }
        emitters.remove(targetId);
        log.info("[SSE Hub] {} cleanup target={} channelKey={}", reason, targetId, channelKey);
    }
}
