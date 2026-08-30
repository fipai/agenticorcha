package com.nxin.chatbot.sse.support;

import com.nxin.chatbot.sse.controller.SseEmitterAsyncServer;
import com.nxin.chatbot.sse.controller.SseEmitterServer;
import com.nxin.chatbot.sse.enums.SSEChannel;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

public final class SseChannelRegistry {

    private SseChannelRegistry() {
    }

    public static Map<String, SseEmitter> emitters(SSEChannel channel) {
        if (channel == SSEChannel.ASYNC) {
            return SseEmitterAsyncServer.onlineUserEmitters;
        }
        return SseEmitterServer.onlineUserEmitters;
    }

    public static String topicPrefix(SSEChannel channel) {
        if (channel == SSEChannel.ASYNC) {
            return SseEmitterAsyncServer.CHAT_BOT_LLM_SSE_CHANNEL;
        }
        return SseEmitterServer.CHAT_BOT_LLM_SSE_CHANNEL;
    }
}

