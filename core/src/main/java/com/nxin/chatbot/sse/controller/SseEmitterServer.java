package com.nxin.chatbot.sse.controller;

import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.listener.LLMMessageListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sse 推送
 *
 * @author slj
 * @date 2022/09/07 17:17
 **/
@Slf4j
@Component
@RequiredArgsConstructor
public class SseEmitterServer {
    public final static String CHAT_BOT_LLM_SSE_CHANNEL = "chat_bot_llm_sse_channel:";
    public static final Map<String, SseEmitter> onlineUserEmitters = new ConcurrentHashMap<>(100);
    // 记录Topic与监听器ID的映射
    private static final Map<String, Integer> TOPIC_LISTENER_IDS = new ConcurrentHashMap<>(100);

    private final LLMMessageListener llmMessageListener;
    private final SseEmitterHub sseEmitterHub;
    private final RedissonClient redissonClient;

    /**
     * 创建会议连接并返回 SseEmitter
     *
     * @return SseEmitter
     */
    public SseEmitter connect(WebhookVo params) {
        return sseEmitterHub.connect(
                params,
                CHAT_BOT_LLM_SSE_CHANNEL,
                onlineUserEmitters,
                TOPIC_LISTENER_IDS,
                llmMessageListener,
                redissonClient
        );
    }
}
