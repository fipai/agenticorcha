package com.nxin.chatbot.schedule.enums;

import lombok.Getter;

@Getter
public enum CompanySyncStatusEnum {
    PENDING(0),
    IN_PROGRESS(1),
    SUCCESS(2),
    FAILED(3);

    private final int code;

    CompanySyncStatusEnum(int code) {
        this.code = code;
    }
}
