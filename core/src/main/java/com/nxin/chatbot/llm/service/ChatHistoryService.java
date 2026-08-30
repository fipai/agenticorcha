package com.nxin.chatbot.llm.service;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.llm.kimi.tools.ChatCompletionMessage;
import com.nxin.chatbot.llm.domain.ChatHistory;

import java.util.List;

/**
 * 大模型聊天记录服务
 */
public interface ChatHistoryService {
    /**
     * 1、增加聊天记录
     *
     * @param chatHistory 记录
     */

    void addChatHistory(ChatHistory chatHistory);

    /**
     * 2、获取分析通道模型聊天记录
     *
     * @param messageRound 轮次
     * @return 聊天记录
     */
    JSONArray getAnalysisChatHistoryByMessageRound(String messageRound);

    List<ChatCompletionMessage> getChatHistoryByMessageRoundAndRoleType(String messageRound, Byte roleType);
}
