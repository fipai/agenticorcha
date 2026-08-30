package com.nxin.common.enums;

/**
 * 用户类型
 *
 * @author jinxianglong
 */
public enum UserType {
    /**
     * 属性
     */
    DEFAULT("平台运营", 0), FARM("养殖厂", 1), LABORATORY("实验室", 2), VETERINARY("兽医", 3);

    /**
     * 类型名称
     */
    private final String name;

    /**
     * code
     */
    private final int code;

    /**
     * 构造方法
     *
     * @param name 名称
     * @param code code
     */
    UserType(String name, int code) {
        this.name = name;
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public int getCode() {
        return code;
    }
}
