package com.nxin.chatbot.digital.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * function_detail.create_mode：技能创建方式。
 * <p>
 * 兼容版（{@code version_type=1}）固定为 {@link #LEGACY_DEFAULT}；
 * 标准版（{@code version_type=2}）使用 {@link #IDEA_GENERATE} / {@link #PACKAGE_IMPORT} 区分来源。
 */
@Getter
@RequiredArgsConstructor
public enum FunctionCreateModeEnum {

    LEGACY_DEFAULT(0, "兼容版默认"),
    IDEA_GENERATE(1, "输入思路生成"),
    PACKAGE_IMPORT(2, "导入标准技能包");

    private final int code;
    private final String desc;

    public boolean matches(Integer createMode) {
        return createMode != null && createMode == code;
    }
}
