package com.nxin.chatbot.sse.job;

import com.nxin.chatbot.sse.controller.SseEmitterServer;
import com.nxin.chatbot.sse.support.SseHeartbeatSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时向 CHAT_BOT / BYPASS 活跃 SSE 连接推送 ping，防止 nginx 等代理默认 read timeout 断连。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "chatbot.sse.heartbeat.enabled", havingValue = "true", matchIfMissing = true)
public class SseHeartbeatJob {

    private final SseHeartbeatSupport sseHeartbeatSupport;

    @Value("${chatbot.sse.heartbeat.log-active-threshold:0}")
    private int logActiveThreshold;

    @Scheduled(fixedDelayString = "${chatbot.sse.heartbeat.interval-ms:25000}")
    public void heartbeat() {
        int active = sseHeartbeatSupport.sendHeartbeat(SseEmitterServer.onlineUserEmitters);
        if (logActiveThreshold > 0 && active >= logActiveThreshold) {
            log.info("[SseHeartbeat] activeConnections={}", active);
        }
    }
}
