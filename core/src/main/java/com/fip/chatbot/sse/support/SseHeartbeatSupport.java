package com.nxin.chatbot.sse.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * SSE 连接心跳：在长静默期（如 OpenClaw 工具调用）向活跃 emitter 推送 ping，避免代理空闲断连。
 */
@Slf4j
@Component
public class SseHeartbeatSupport {

    public int sendHeartbeat(Map<String, SseEmitter> emitters) {
        if (emitters == null || emitters.isEmpty()) {
            return 0;
        }
        ChatChannelEvent ping = ChatChannelEvent.getStartEvent(CallbackType.PING.getCode(), null, null);
        String payload = JSONObject.toJSONString(ping);
        List<String> deadTargets = new ArrayList<>();
        for (Map.Entry<String, SseEmitter> entry : emitters.entrySet()) {
            String targetId = entry.getKey();
            SseEmitter emitter = entry.getValue();
            if (emitter == null) {
                deadTargets.add(targetId);
                continue;
            }
            try {
                emitter.send(SseEmitter.event().name("message").data(payload));
            } catch (Exception e) {
                deadTargets.add(targetId);
                log.info("[SseHeartbeat] send failed target={} reason={}", targetId, e.getMessage());
            }
        }
        for (String targetId : deadTargets) {
            SseEmitter removed = emitters.remove(targetId);
            if (removed != null) {
                try {
                    removed.completeWithError(new IllegalStateException("heartbeat send failed"));
                } catch (Exception ignore) {
                    // no-op
                }
            }
        }
        return emitters.size();
    }
}
