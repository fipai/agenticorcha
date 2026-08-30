package com.nxin.chatbot.digital.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 数字人多语言表
 *
 * @author system
 */
@Data
public class DigitalHumanI18n implements Serializable {
    /**
     * ID
     */
    private Long id;

    /**
     * 数字人ID
     */
    private Long humanId;

    /**
     * 语言代码：支持ISO 639-1语言代码及变体（如：zh、zh-TW、zh-CN、en、en-US等）
     */
    private String languageCode;

    /**
     * 数字人名称（多语言）
     */
    private String name;

    /**
     * 问候语（多语言）
     */
    private String greetings;

    /**
     * 描述（多语言）
     */
    private String summary;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}

