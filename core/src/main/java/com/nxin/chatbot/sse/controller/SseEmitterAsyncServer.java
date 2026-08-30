package com.nxin.chatbot.sse.controller;


import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.entity.PublishDTO;
import com.nxin.chatbot.sse.listener.LLMMessageListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Sse 推送 异步消息处理通道
 *
 * @author slj
 * @date 2025/12/22 14:25
 **/
@Slf4j
@Component
@RequiredArgsConstructor
public class SseEmitterAsyncServer {
    public final static String CHAT_BOT_LLM_SSE_CHANNEL = "async_chat_bot_llm_sse_channel:";
    public static final Map<String, SseEmitter> onlineUserEmitters = new ConcurrentHashMap<>(100);
    // 记录Topic与监听器ID的映射
    private static final Map<String, Integer> TOPIC_LISTENER_IDS = new ConcurrentHashMap<>(100);

    private final LLMMessageListener llmMessageListener;
    private final RedissonClient redissonClient;

    /**
     * 创建会议连接并返回 SseEmitter
     *
     * @return SseEmitter
     */
    public SseEmitter connect(WebhookVo params) {

        if (params.getBoId() == null) {
            throw new IllegalArgumentException("boId不能为空");
        }
        // 1个用户1个连接
        String targetId = params.getBoId();
        String channelKey = CHAT_BOT_LLM_SSE_CHANNEL + targetId;
        log.info("targetId：{}", targetId);

        if (onlineUserEmitters.containsKey(targetId)) {
            SseEmitter emitter = onlineUserEmitters.remove(targetId);
            try {
                log.info("您已被顶下线...");
//                emitter.send("您已被顶下线...");
            } finally {
                emitter.complete();
            }
        }
        // 设置超时时间(和token有效期一致，超时后不再推送消息)，0表示不过期。默认30秒，超过时间未完成会抛出异常：AsyncRequestTimeoutException
//        SseEmitterUTF8 sseEmitter = new SseEmitterUTF8(0L);
        SseEmitter sseEmitter = new SseEmitter(SseConfig.TIMEOUT_5H);
        // 注册回调
        sseEmitter.onCompletion(completionCallBack(targetId));
        sseEmitter.onError(errorCallBack(targetId));
        sseEmitter.onTimeout(timeoutCallBack(targetId));
        onlineUserEmitters.put(targetId, sseEmitter);

        log.info("onlineUserEmitters:{}", onlineUserEmitters);

        // 订阅个人站内消息
        log.info("[1]监听topic:{}", CHAT_BOT_LLM_SSE_CHANNEL + targetId);
        RTopic topic = redissonClient.getTopic(channelKey);
        // 仅首次订阅时需要增加监听器，否则容器内会存在多个监听器，一条消息个人会收到数次
        if (topic.countListeners() == 0) {
            int listenerId = topic.addListener(PublishDTO.class, llmMessageListener);
            TOPIC_LISTENER_IDS.put(channelKey, listenerId);
        }
        log.info("[2]监听topic-topic.countListeners:{}", topic.countListeners());
//        sseEmitter.send(String.format("%s号会议，欢迎登录！", meetingId));
        //3.1 发送start 信息
        ChatChannelEvent startEvent = ChatChannelEvent.getStartEvent(CallbackType.START.getCode(), null, null);
        ChatChannelEvent replyEvent = ChatChannelEvent.getStartEvent(CallbackType.REPLY.getCode(), null, null);
        if(true) {
            //znt
        }
        //入库
        ChatChannelEvent finish = ChatChannelEvent.getStartEvent(CallbackType.END.getCode(), null, null);
        try {
            sseEmitter.send(JSONObject.toJSONString(startEvent));
            //异步2秒后
            sseEmitter.complete();
        } catch (IOException e) {
            log.error("[ChatChannelAsyncServer]sseEmitter 发送async start 信息失败：targetId{}，异常{}", targetId, e.getMessage());
        }
        log.info("【SSE】 用户 {} 连接异步消息通道 channelKey:{}", targetId, channelKey);
        return sseEmitter;
    }

    private Runnable completionCallBack(String targetId) {
        return () -> {
            log.info("【SSE】用户 {} 连接结束", targetId);
            String channelKey = CHAT_BOT_LLM_SSE_CHANNEL + targetId;
            Integer listenerId = TOPIC_LISTENER_IDS.remove(channelKey);
            if (listenerId != null) {
                redissonClient.getTopic(channelKey).removeListener(listenerId);
            }
            onlineUserEmitters.remove(targetId);
        };
    }

    private Runnable timeoutCallBack(String targetId) {
        return () -> {
            log.info("【SSE】用户 {} 连接超时", targetId);
            String channelKey = CHAT_BOT_LLM_SSE_CHANNEL + targetId;
            Integer listenerId = TOPIC_LISTENER_IDS.remove(channelKey);
            if (listenerId != null) {
                redissonClient.getTopic(channelKey).removeListener(listenerId);
            }
            onlineUserEmitters.remove(targetId);
        };
    }

    private Consumer<Throwable> errorCallBack(String targetId) {
        return throwable -> {
            log.info("【SSE】用户 {} 连接异常", targetId);
            String channelKey = CHAT_BOT_LLM_SSE_CHANNEL + targetId;
            Integer listenerId = TOPIC_LISTENER_IDS.remove(channelKey);
            if (listenerId != null) {
                redissonClient.getTopic(channelKey).removeListener(listenerId);
            }
            onlineUserEmitters.remove(targetId);
        };
    }
}
