package com.nxin.chatbot.digital.enums;

import lombok.Getter;

/**
 * 功能（function）绑定目标的类型，通常对应库表等业务中的类型整型码（如 {@code binding_type}）。
 * <p>取值与 {@link com.nxin.chatbot.common.constants.ConstantsSystem} 中功能外部绑定类型常量一致。</p>
 */
@Getter
public enum FunctionBindTypeEnum {

    /**
     * 数据集
     *
     * @see com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_EXTERNAL_BINDING_TYPE_DATASET
     */
    DATASET(Byte.valueOf("1"), "数据集"),

    /**
     * 新权限中心功能 id
     *
     * @see com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE
     */
    PERMISSION_CENTER_FEATURE_ID(Byte.valueOf("2"), "新权限中心功能id");

    private final byte bindType;
    private final String desc;

    FunctionBindTypeEnum(Byte bindType, String desc) {
        this.bindType = bindType;
        this.desc = desc;
    }

    /**
     * 按类型码解析；未知或 null 返回 null。
     */
    public static FunctionBindTypeEnum fromCode(Byte bindType) {
        if (bindType == null) {
            return null;
        }
        for (FunctionBindTypeEnum value : values()) {
            if (value.bindType == bindType) {
                return value;
            }
        }
        return null;
    }

}
