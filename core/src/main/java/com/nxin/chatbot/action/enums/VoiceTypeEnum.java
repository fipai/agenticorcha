package com.nxin.chatbot.action.enums;

import lombok.Getter;

/**
 * 指标类型
 */
@Getter
public enum VoiceTypeEnum {

    BaiDu("百度", 1),
    MS("微软", 2),
    AiLiYun("阿里云", 3);

    private String name;

    private Integer typeId;

    VoiceTypeEnum(String name, Integer typeId) {
        this.name = name;
        this.typeId = typeId;
    }

    @Override
    public String toString() {
        return "VoiceTypeEnum{" +
                "name='" + name + '\'' +
                ", typeId=" + typeId +
                '}';
    }
}
