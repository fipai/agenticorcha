package com.nxin.chatbot.digital.enums;

public enum SkillsContentTypeEnum {
    NONE(0, ""),
    JSON(1, "application/json"),
    FORM(2, "application/x-www-form-urlencoded");

    private int type;
    private String name;

    public int getType() {
        return type;
    }

    public String getName() {
        return name;
    }

    SkillsContentTypeEnum(int type, String name) {
        this.type = type;
        this.name = name;
    }

    @Override
    public String toString() {
        return "SkillsContentTypeEnum{" +
                "type=" + type +
                ", name='" + name + '\'' +
                '}';
    }

    public static String getContentTypeName(int type) {
        for (SkillsContentTypeEnum value : SkillsContentTypeEnum.values()) {
            if (value.getType() == type) {
                return value.getName();
            }
        }
        return "";
    }
}

