package com.nxin.common.enums;

/**
 * 错误枚举
 *
 * @author wenyongyuan
 */
public enum ExceptionCodeEnum {
    /**
     * 类型
     */
    REQUIRE_GROUP_AND_ENTERPRISE(-1, "未获取到数据，enterpriseId和groupId必须传递数值！"),
    REQUIRE_GROUP(-1, "集团ID为空！");

    /**
     * code
     */
    private int code;


    /**
     * 描述
     */
    private String desc;

    ExceptionCodeEnum() {
    }

    ExceptionCodeEnum(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    public int getCode() {
        return code;
    }

    public String getDesc() {
        return desc;
    }

    @Override
    public String toString() {
        return "ExceptionCodeEnum{" +
                "code=" + code +
                ", desc='" + desc + '\'' +
                '}';
    }
}
