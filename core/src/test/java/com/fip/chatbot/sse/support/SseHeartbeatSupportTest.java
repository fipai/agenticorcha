package com.nxin.chatbot.sse.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.enums.CallbackType;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SseHeartbeatSupportTest {

    @Test
    void sendHeartbeat_removesDeadEmitterAndKeepsAlive() throws Exception {
        SseHeartbeatSupport support = new SseHeartbeatSupport();
        Map<String, SseEmitter> emitters = new ConcurrentHashMap<>();

        SseEmitter alive = new SseEmitter(60_000L);
        emitters.put("alive-q", alive);
        emitters.put("dead-q", null);

        int remaining = support.sendHeartbeat(emitters);

        assertEquals(1, remaining);
        assertTrue(emitters.containsKey("alive-q"));
        alive.complete();
    }

    @Test
    void pingEventUsesExpectedCode() {
        assertEquals("ping", CallbackType.PING.getCode());
    }
}
