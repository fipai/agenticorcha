package com.nxin.chatbot.action.enums;

/**
 * 入参枚举值format
 */
public enum InParametersEnumFormatEnum {

    NAME(1 ,"[{name:四川}]"),
    NAME_VALUE(2, "[{name:指标名称，value:指标id}]");

    private int type;

    private String desc;

    InParametersEnumFormatEnum() {
    }

    InParametersEnumFormatEnum(int type, String desc) {
        this.type = type;
        this.desc = desc;
    }

    public int getType() {
        return type;
    }

    public void setType(int type) {
        this.type = type;
    }

    public String getDesc() {
        return desc;
    }

    public void setDesc(String desc) {
        this.desc = desc;
    }

    @Override
    public String toString() {
        return "inParametersEnumFormatEnum{" +
                "type=" + type +
                ", desc='" + desc + '\'' +
                '}';
    }
}
