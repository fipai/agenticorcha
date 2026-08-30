package com.nxin.chatbot.digital.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Optional;

/**
 * function_detail.create_state：-1 无/未进入流程、0 创建中、1 初步创建完成、2 完成创建、
 * 3 创建失败、4 基本数据生成完成、5 已发布（publish 成功后写入）。
 * 处于 0~4 时 lifecycle {@code state} 应为 3（创建中）；改版时 {@code state=1} 且 create_state 为 0~4。
 */
@Getter
@RequiredArgsConstructor
public enum FunctionDetailCreateStateEnum {
    NONE(-1, "无"),
    CREATING(0, "创建中"),
    PRELIMINARY_CREATED(1, "初步创建完成"),
    CREATION_COMPLETE(2, "完成创建"),
    CREATION_FAILED(3, "创建失败"),
    BASIC_DATA_ONLY(4, "基本数据生成完成（还是创建失败）"),
    PUBLISHED(5, "已发布");

    private final int code;
    private final String desc;

    public static FunctionDetailCreateStateEnum resolve(Integer code) {
        if (code == null) {
            return NONE;
        }
        for (FunctionDetailCreateStateEnum e : values()) {
            if (e.code == code) {
                return e;
            }
        }
        return NONE;
    }

    /** 判断库表 create_state 是否等于本枚举码 */
    public boolean matches(Integer createState) {
        return createState != null && createState == code;
    }

    public static boolean is(Integer createState, FunctionDetailCreateStateEnum expected) {
        return expected != null && expected.matches(createState);
    }

    /** create_state 为 0~4 时表示处于创建流程，对应 lifecycle state=3。 */
    public static boolean isInCreationFlow(Integer createState) {
        if (createState == null) {
            return false;
        }
        return createState >= CREATING.code && createState <= BASIC_DATA_ONLY.code;
    }

    /** 是否为三方 processDesc 回调可上报的状态（1~4）。 */
    public boolean isProcessDescCallbackStatus() {
        return this == PRELIMINARY_CREATED || this == CREATION_COMPLETE
            || this == CREATION_FAILED || this == BASIC_DATA_ONLY;
    }

    /**
     * 解析三方 processDesc 回调 {@code status}（字符串形式的 create_state 码：1~4）。
     */
    public static Optional<FunctionDetailCreateStateEnum> resolveProcessDescCallbackStatus(String status) {
        if (status == null || status.isBlank()) {
            return Optional.empty();
        }
        try {
            FunctionDetailCreateStateEnum resolved = resolve(Integer.parseInt(status.trim()));
            return resolved.isProcessDescCallbackStatus() ? Optional.of(resolved) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
