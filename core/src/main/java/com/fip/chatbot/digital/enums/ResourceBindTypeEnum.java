package com.nxin.chatbot.digital.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * {@code function_detail.resource_bind_type}：1 仅工具 / 2 仅数据集 / 3 工具+数据集（预留）。
 */
@Getter
@RequiredArgsConstructor
public enum ResourceBindTypeEnum {

    TOOL_ONLY(1),
    DATASET_ONLY(2),
    BOTH_RESERVED(3);

    private final int code;

    /**
     * 与库表、入参解析一致：null 或非法数值按「仅工具」。
     */
    public static ResourceBindTypeEnum resolve(Integer raw) {
        if (raw == null) {
            return TOOL_ONLY;
        }
        return switch (raw) {
            case 2 -> DATASET_ONLY;
            case 3 -> BOTH_RESERVED;
            default -> TOOL_ONLY;
        };
    }

    /** 管理端允许写入主档：1、2（工具+数据集暂不支持）。 */
    public boolean isAllowedForManageSave() {
        return this != BOTH_RESERVED;
    }

    public boolean allowsToolBinding() {
        return this == TOOL_ONLY || this == BOTH_RESERVED;
    }

    public boolean allowsDatasetBinding() {
        return this == DATASET_ONLY || this == BOTH_RESERVED;
    }

    /**
     * 解析库表/入参：null 或非法时按「仅工具」。
     */
    public static int resolveResourceBindType(Integer raw) {
        return resolve(raw).getCode();
    }

    /**
     * 管理端是否允许将 {@code resource_bind_type} 写入主档：1、2（3 暂不支持）；
     * 入参 {@code null} 表示未携带该字段，视为不触发本项校验（由上层决定是否必填）。
     */
    public static boolean isResourceBindTypeAllowedForManageSave(Integer raw) {
        if (raw == null) {
            return true;
        }
        return resolve(raw).isAllowedForManageSave();
    }

}
