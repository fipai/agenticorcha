package com.nxin.chatbot.sse.service;

import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.enums.SSEChannel;

/**
 * SSE 统一推送出口
 * 策略：优先直连本实例的 SseEmitter；若不在线则降级到 Redis Pub/Sub 分发。
 *
 * @author agenticorcha-console-service
 * @date 2026-03-03
 */
public interface SsePushService {

    /**
     * 推送 SSE 事件
     *
     * @param channel  SSE 通道类型（CHAT_BOT / BYPASS / ASYNC）
     * @param targetId 目标用户标识（通常为 questionId）
     * @param event    事件内容
     */
    void push(SSEChannel channel, String targetId, ChatChannelEvent event);
}
