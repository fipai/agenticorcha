package com.nxin.chatbot.digital.enums;

public enum HumanType {
    SYSTEM(0, "系统"),
    ENTERPRISE(1, "企业"),
    INDIVIDUAL(2, "个人");

    private final int id;
    private final String name;

    HumanType(int id, String name) {
        this.id = id;
        this.name = name;
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}

