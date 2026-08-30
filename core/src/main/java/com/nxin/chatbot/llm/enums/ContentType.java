package com.nxin.chatbot.llm.enums;

import com.nxin.chatbot.common.utils.StringUtils;
import lombok.Getter;

/**
 * 回复内容类型
 */
@Getter
public enum ContentType {
    TEXT("text","文本格式"),
    IMAGE("image","图片格式"),
    VIDEO("video","视频格式"),
    AUDIO("audio","音频格式"),
    PDF("pdf","pdf文本格式"),
    HTML("html","html文本格式"),
    MARKDOWN("markdown","markdown文本格式");
    private final String code;
    private final String remark;
    ContentType(String code, String remark) {
        this.code = code;
        this.remark = remark;
    }
    public static ContentType getInstance(String code) {
        if (StringUtils.isNotEmpty(code)) {
            for (ContentType contentType : ContentType.values()) {
                if (contentType.getCode().equals(code)) {
                    return contentType;
                }
            }
        }
        return MARKDOWN;
    }

}
