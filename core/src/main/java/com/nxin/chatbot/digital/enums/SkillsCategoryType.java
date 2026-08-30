package com.nxin.chatbot.digital.enums;

public enum SkillsCategoryType {
    METABASE(1, "metabase接口"),
    MANUAL(2, "手动注册api接口")
    ;

    private int id;
    private String name;

    public void setId(int id) {
        this.id = id;
    }

    public void setName(String name) {
        this.name = name;
    }

    SkillsCategoryType(int id, String name) {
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
        return "SkillsCategoryType{" +
                "id=" + id +
                ", name='" + name + '\'' +
                '}';
    }
}

