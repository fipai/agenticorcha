package com.nxin.chatbot.conversation.enums;

import lombok.Getter;

/**
 * 消息链类型：1-公众号消息、2-ChatBotService消息
 */
@Getter
public enum MessageChannelType {
    ACCOUNTS(1, "智农通公众号ID"),
    CHAT_BOT(3, "ChatBot数字人Id");

    private final int id;
    private final String name;

    MessageChannelType(int id, String name) {
        this.id = id;
        this.name = name;
    }

}

