package com.nxin.chatbot.digital.enums;

import java.util.Optional;

import lombok.Getter;

/**
 * 指令业务类型（command / command_group 的 command_type），与前端字典一致。
 */
@Getter
public enum DigitalCommandTypeEnum {

    COMMON(1, "常用指令"),
    AI_HOME(2, "ai首页"),
    REPORT(3, "报表"),
    AI_BRAIN(4, "AI大脑");

    private final int value;
    private final String label;

    DigitalCommandTypeEnum(int value, String label) {
        this.value = value;
        this.label = label;
    }

    public static Optional<DigitalCommandTypeEnum> fromValue(Integer code) {
        if (code == null) {
            return Optional.empty();
        }
        for (DigitalCommandTypeEnum e : values()) {
            if (e.value == code) {
                return Optional.of(e);
            }
        }
        return Optional.empty();
    }

    /** 未传业务类型时回落到常用指令。 */
    public static int orCommon(Integer code) {
        return code != null ? code : COMMON.value;
    }
}
