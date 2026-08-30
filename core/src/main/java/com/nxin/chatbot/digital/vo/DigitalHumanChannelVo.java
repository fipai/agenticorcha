package com.nxin.chatbot.digital.vo;

import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 数字人绑定通道展示（含 bot_channel 快照）
 */
@Data
public class DigitalHumanChannelVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long botId;

    private String name;

    /** bot_channel.definition */
    private String definition;

    private Byte roleType;

    private String modelName;

    /** 模型来源类型：1-官方模型 2-AI中台 3-自建模型 */
    private Integer modelType;

    /** 数字人该通道 AppKey（管理端） */
    private String appKey;

    /** bot_channel.remark */
    private String remark;

    private Boolean defaultType;

    private Integer sort;

    /** remark 空白时为 true */
    private Boolean remarkMissing;

    /** 启用功能 code 列表（多选） */
    private List<String> featureCodes;

    /** 扩展配置 JSON 对象 */
    private JSONObject extConfig;

    /** MyBatis 映射用，对外不序列化 */
    @JsonIgnore
    private String featureCodesRaw;

    @JsonIgnore
    private String extConfigRaw;
}
