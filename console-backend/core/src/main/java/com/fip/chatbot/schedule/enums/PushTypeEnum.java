package com.fip.chatbot.schedule.enums;

import lombok.Getter;

public enum PushTypeEnum {
    CHAT(1),
    EMAIL(2);

    @Getter
    private final int code;

    PushTypeEnum(int code) {
        this.code = code;
    }
}
