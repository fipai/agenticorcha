package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 数字人绑定通道 digital_human_channel
 */
@Data
public class DigitalHumanChannel implements Serializable {

    private Long id;

    private Long humanId;

    private Long botId;

    /**
     * 是否该数字人默认通道：false-否 true-是
     */
    private Boolean defaultType;

    private Integer sort;

    /** 数字人该通道模型名覆盖 */
    private String modelName;

    /** 模型来源类型：1-官方模型 2-AI中台 3-自建模型（对齐 llm_config.model_type） */
    private Integer modelType;

    /** 数字人该通道 AppKey 覆盖 */
    private String appKey;

    /** 启用功能 code 列表，逗号分隔 */
    private String featureCodes;

    /** 扩展配置 JSON 对象字符串 */
    private String extConfig;

    /**
     * 1-正常 0-删除
     */
    private Boolean status;

    private Long createBy;

    private Date createTime;

    private Long updateBy;

    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
