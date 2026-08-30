package com.nxin.chatbot.digital.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * {@code function_detail.version_type}：1 兼容版 / 2 标准版。
 */
@Getter
@RequiredArgsConstructor
public enum FunctionVersionTypeEnum {

    LEGACY(1, "兼容版"),
    STANDARD(2, "标准版");

    private final int code;
    private final String label;

    /**
     * 与库表、入参解析一致：null 或非法数值按「兼容版」。
     */
    public static FunctionVersionTypeEnum resolve(Integer raw) {
        if (raw == null) {
            return LEGACY;
        }
        for (FunctionVersionTypeEnum e : values()) {
            if (e.code == raw) {
                return e;
            }
        }
        return LEGACY;
    }

    public static boolean isValid(Integer raw) {
        if (raw == null) {
            return false;
        }
        for (FunctionVersionTypeEnum e : values()) {
            if (e.code == raw) {
                return true;
            }
        }
        return false;
    }

    /** 判断库表 version_type 是否等于本枚举码 */
    public boolean matches(Integer versionType) {
        return versionType != null && versionType == code;
    }

    public static boolean is(Integer versionType, FunctionVersionTypeEnum expected) {
        return expected != null && expected.matches(versionType);
    }

    /** 是否标准版（查询、同步、instruction 校验等常用判断）。 */
    public static boolean isStandard(Integer versionType) {
        return STANDARD.matches(versionType);
    }

    public boolean requiresInstructionOnCreate() {
        return this == STANDARD;
    }
}
