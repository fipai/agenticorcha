package com.nxin.chatbot.conversation.enums;

import lombok.Getter;

/**
 * chat_message_conversation.conversation_type
 */
@Getter
public enum ConversationType {
    NORMAL(1, "正常会话"),
    TASK(2, "任务会话"),
    AISICLAW_PUSH(3, "爱思claw消息推送");

    private final int code;
    private final String label;

    ConversationType(int code, String label) {
        this.code = code;
        this.label = label;
    }
}
