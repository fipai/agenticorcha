package com.nxin.chatbot.conversation.enums;

import lombok.Getter;

/**
 * 消息通道 2025-02-22 slj
 */
@Getter
public enum MessageChannel {
    ZNT("znt", "智农通消息通道"),
    CHAT_BOT("chat_bot", "chat_bot消息通道");

    private final String code;
    private final String name;

    MessageChannel(String code, String name) {
        this.code = code;
        this.name = name;
    }

}
