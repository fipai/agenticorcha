package com.nxin.chatbot.conversation.service;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.rasa.vo.WebhookVo;

/**
 * 按 {@code msgInput.appendSessionContentType=1} 从 {@code chat_message_history} 拼装会话上下文（当前仅 ZXH2 通道使用）。
 */
public interface ConversationSessionContextService {

    /**
     * 读取本地 history，返回可前置到 {@code user_chats} 的上下文数组；未开启注入或无数据时返回空数组。
     */
    JSONArray buildUserChatsPrefix(WebhookVo webhookVo);
}
