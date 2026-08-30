package com.nxin.chatbot.llm.kimi.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 数字人kimi文件
 * digital_human_kimi_file
 */
@Data
public class DigitalHumanKimiFile implements Serializable {
    /**
     * 数字人识别码 dh type 202307131200 00001
     */
    private String code;

    /**
     * kimi 文件id
     */
    private String id;

    /**
     * 文件名称
     */
    private String filename;

    /**
     * 文件信息
     */
    private String fileinfo;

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