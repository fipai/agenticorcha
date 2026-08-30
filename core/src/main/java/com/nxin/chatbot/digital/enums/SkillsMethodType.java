package com.nxin.chatbot.digital.enums;

public enum SkillsMethodType {
    POST(1, "POST"),
    GET(2, "GET");

    private int id;
    private String name;

    public void setId(int id) {
        this.id = id;
    }

    public void setName(String name) {
        this.name = name;
    }

    SkillsMethodType(int id, String name) {
        this.id = id;
        this.name = name;
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    @Override
    public String toString() {
        return "SkillsMethodType{" +
                "id=" + id +
                ", name='" + name + '\'' +
                '}';
    }

    public static String getMethodName(int id) {
        for (SkillsMethodType value : SkillsMethodType.values()) {
            if (value.getId() == id) {
                return value.getName();
            }
        }
        return null;
    }
}

