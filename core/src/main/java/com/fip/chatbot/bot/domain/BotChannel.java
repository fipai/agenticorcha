package com.nxin.chatbot.bot.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.List;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.nxin.common.entity.PageInfo;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;


/**
 * bot_channel
 * @author 
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper=false)
public class BotChannel extends PageInfo implements Serializable {
    /**
     * ID
     */
    private Long botId;

    /**
     * 通道名称
     */
    @NotBlank(message = "名称: 请输入2-10位的汉字数字")
    @Size(min = 2, max = 20, message = "数字人名称: 请输入2-10位的汉字数字")
    private String name;

    /**
     * 企业ID
     */
    private Long enterpriseId;

    /**
     * 数据人角色类型：0-解答型/聊天LLM-2, 1-分析型/场景LLM-1，2-规则型/Rasa 3-Agent/wokflow dify 4-Kimi 5-Report 6-猪小慧2.0
     */
    @Min(value = 0, message = "请选择角色类型：0-解答型/聊天LLM-2, 1-分析型/场景LLM-1，2-规则型/Rasa " +
            "3-Agent/wokflow dify  4-Kimi 5-Report 6-猪小慧2.0")
    @Max(value = 100, message = "请选择角色类型：0-解答型/聊天LLM-2, 1-分析型/场景LLM-1，2-规则型/Rasa " +
            "3-Agent/wokflow dify  4-Kimi 5-Report 6-猪小慧2.0")
    private Byte roleType;

    /**
     * 模型场景 pig_farm_assistant-猪场助手
     */
    private String scenario;

    /**
     * 默认模型名：chatglm2-6b chatllama2-6b gpt-3.5-turbo-0613
     */
    private String modelName;

    /**
     * 答复倾向：1-更具创造力，0.5-更具平衡性, 0-更具精确性
     */
    private String temperature;

    /**
     * 默认类型 0-非默认 1-默认
     */
    private Boolean defaultType;

    /**
     * 定义
     */
    private String definition;

    /**
     * 描述 100字以内
     */
    private String remark;

    /**
     * host-https://10.100.12.25:8080
     */
    @NotBlank
    private String host;

    /**
     * path-/webhook
     */
    @NotBlank
    private String path;

    /**
     *dify app-key
     */
    private String appKey;

    /**
     * HTTP 请求头名称，如 Authorization
     */
    private String authKey;

    /**
     * HTTP 请求头取值，如 Bearer xxx
     */
    private String authValue;

    /**
     *dify response_mode 流式-streaming 阻塞式-blocking
     */
    private String responseMode;

    private Integer sort;

    /**
     * 状态：0-删除,1-正常
     */
    private Boolean status;

    /**
     * 创建人ID
     */
    private Long createBy;

    /**
     * 创建人名称
     */
    private String createName;

    /**
     * 更新人ID
     */
    private Long updateBy;

    /**
     * 更新人名称
     */
    private String updateName;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;


    /**
     * 功能绑定的技能元数据
     */
    private FunctionSkillMetaInfo functionSkillMetaInfo;

    /**
     * 当前选路通道绑定的对话功能 code（运行时叠加，非库表字段）
     */
    private List<String> channelFeatureCodes;

    /**
     * 当前选路通道绑定的扩展配置 JSON（运行时叠加，非库表字段）
     */
    private JSONObject channelExtConfig;

    @Serial
    private static final long serialVersionUID = 1L;
}