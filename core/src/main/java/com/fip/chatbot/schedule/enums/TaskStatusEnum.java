package com.nxin.chatbot.schedule.enums;

import lombok.Getter;

/**
 * 任务实例状态（与 schedule_task_instance.status 一致）
 */
@Getter
public enum TaskStatusEnum {
    INIT(0),
    READY(1),
    RUNNING(2),
    SUCCESS(3),
    FAILED(4),
    CANCELLED(5);

    private final int code;

    TaskStatusEnum(int code) {
        this.code = code;
    }

    public static TaskStatusEnum fromCode(int code) {
        for (TaskStatusEnum e : values()) {
            if (e.code == code) {
                return e;
            }
        }
        throw new IllegalArgumentException("unknown task status: " + code);
    }

    public boolean isTerminal() {
        return this == SUCCESS || this == FAILED || this == CANCELLED;
    }
}
