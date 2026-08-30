package com.nxin.chatbot.digital.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * function_detail.state（生命周期）：-1 已删除、0 已下线、1 已发布、2 开发中、3 技能创建中。
 * 创建流程细粒度状态见 {@link FunctionDetailCreateStateEnum}（create_state 为 0~4 时 lifecycle state 应为 3）。
 */
@Getter
@RequiredArgsConstructor
public enum FunctionDetailStateEnum {
    DELETED(-1, "已删除"),
    INACTIVE(0, "已下线"),
    PUBLISHED(1, "已发布"),
    DEVELOPING(2, "开发中"),
    CREATING(3, "创建中");

    private final int code;
    private final String desc;

    public static FunctionDetailStateEnum resolve(Integer code) {
        if (code == null) {
            return INACTIVE;
        }
        for (FunctionDetailStateEnum e : values()) {
            if (e.code == code) {
                return e;
            }
        }
        return INACTIVE;
    }

    /** 判断库表 state 是否等于本枚举码 */
    public boolean matches(Integer state) {
        return state != null && state == code;
    }

    public static boolean is(Integer state, FunctionDetailStateEnum expected) {
        return expected != null && expected.matches(state);
    }
}
