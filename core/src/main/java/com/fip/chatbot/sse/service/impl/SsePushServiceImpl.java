package com.nxin.chatbot.sse.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.entity.PublishDTO;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.chatbot.conversation.support.StreamLogTags;
import com.nxin.chatbot.llm.support.ChannelReplyTimingSupport;
import com.nxin.chatbot.sse.service.SsePushService;
import com.nxin.chatbot.sse.support.SseChannelRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/**
 * SSE 统一推送实现
 * 优先直连本实例 emitter，连接不在线或发送失败时降级到 Redis Pub/Sub。
 *
 * @author agenticorcha-console-service
 * @date 2026-03-03
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SsePushServiceImpl implements SsePushService {

    private final RedissonClient redissonClient;
    private final ChannelReplyTimingSupport channelReplyTimingSupport;

    @Override
    public void push(SSEChannel channel, String targetId, ChatChannelEvent event) {
        channelReplyTimingSupport.onOutboundEvent(channel, targetId, event);
        Map<String, SseEmitter> emitters = getEmitters(channel);
        if (emitters.containsKey(targetId)) {
            SseEmitter emitter = emitters.get(targetId);
            try {
                emitter.send(SseEmitter.event().name("message").data(JSONObject.toJSONString(event)));
                if (event != null && CallbackType.FINISH.getCode().equals(event.getEvent())) {
                    Thread.sleep(50);
                    emitter.complete();
                }
                return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                emitters.remove(targetId);
                try {
                    emitter.completeWithError(e);
                } catch (Exception ignore) {
                    // no-op
                }
                log.info("[SsePushService] 直连发送被中断，降级 Redis publish: channel={}, target={}, reason={}",
                        channel, targetId, e.getMessage());
            } catch (Exception e) {
                emitters.remove(targetId);
                try {
                    emitter.completeWithError(e);
                } catch (Exception ignore) {
                    // no-op
                }
                log.info("[SsePushService] 直连发送失败，降级 Redis publish: channel={}, target={}, reason={}",
                        channel, targetId, e.getMessage());
            }
        }
        publishToRedis(channel, targetId, event);
    }

    private Map<String, SseEmitter> getEmitters(SSEChannel channel) {
        return SseChannelRegistry.emitters(channel);
    }

    private void publishToRedis(SSEChannel channel, String targetId, ChatChannelEvent event) {
        String topicPrefix = SseChannelRegistry.topicPrefix(channel);
        PublishDTO publishDTO = new PublishDTO();
        publishDTO.setScope(Scope.USER);
        publishDTO.setTarget(targetId);
        publishDTO.setContent(event);
        log.info("{}[SsePushService] publish redis: topic={}, target={}, event={}",
                StreamLogTags.PREFIX, topicPrefix + targetId, targetId, event == null ? null : event.getEvent());
        redissonClient.getTopic(topicPrefix + targetId).publish(publishDTO);
    }
}
