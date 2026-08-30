package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.Map;

import com.nxin.chatbot.digital.vo.DigitalHumanVo;
import jakarta.validation.constraints.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import com.fasterxml.jackson.annotation.JsonIgnore;


/**
 * digital_human
 *
 * @author slj
 */
@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = false)
public class DigitalHuman extends DigitalHumanVo implements Serializable {
    /**
     * ID
     */
    private Long id;

    /**
     * 数字人识别码 dh type 202307131200 00001
     */
    private String code;

    /**
     * 企业ID
     */
    private Long enterpriseId;

    /**
     * 数据人角色名-昵称
     */
    @NotBlank(message = "数字人名称: 请输入2-10位的汉字数字")
    @Size(min = 2, max = 10, message = "数字人名称: 请输入2-10位的汉字数字")
    private String name;

    /**
     * 数据人类型：0-系统, 1-公司，2-个人
     */
    @Min(value = 0, message = "请选择类型：0-系统, 1-公司，2-个人")
    @Max(value = 2, message = "请选择类型：0-系统, 1-公司，2-个人")
    private Byte type;

    /**
     * 数据人角色类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi
     */
    @Min(value = 0, message = "请选择角色类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi")
    @Max(value = 100, message = "请选择角色类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi")
    private Byte roleType;

    /**
     * 机器人_通道id
     */
    private Long botId;

    /**
     * 模型名：chatglm2-6b chatllama2-6b gpt-3.5-turbo-0613
     */
    private String modelName;

    /**
     * 模型来源类型：1-官方模型 2-AI中台 3-自建模型（运行时由通道绑定覆盖，非 digital_human 表字段）
     */
    private Integer modelType;

    /**
     * 模型场景： pig_farm_assistant-猪场助手
     */
    private String scenario;

    /**
     * 答复倾向：1-更具创造力，0.5-更具平衡性, 0-更具精确性
     */
    private String temperature;

    /**
     * 是否开启流式回复
     */
    private Boolean flowReply;

    /**
     * 概要描述 50字以内
     */
    private String summary;

    /**
     * 头像地址
     */
    private String portraitUrl;

    /**
     * 3D形象类型 1:3D形象 2:视频文件 3:推流 4：图片
     */
    private Integer imageType;

    /**
     * 图片地址
     */
    private String pictureUrl;

    /**
     * 形象地址
     */
    private String imageUrl;
    /**
     * web端3D形象地址
     */
    private String webVirtualImgUrl;

    /**
     * app端3D形象地址
     */
    private String appVirtualImgUrl;

    /**
     * 推流类型形象地址
     */
    private String pushImgUrl;

    /**
     * 问候语
     */
    private String greetings;

    /**
     * 角色定义（Markdown，最长 2000 字符）
     */
    @NotBlank(message = "角色定义不能为空")
    @Size(min = 5, max = 2000, message = "角色定义长度须为 5-2000 个字符")
    private String definition;

    /**
     * 公众号ID
     */
    @NotNull()
    private Long accountId;

    /**
     * 公众号name
     */
    private String accountName;

    /**
     * 公众号jid
     */
    private String jid;

    /**
     * 业务类型
     */
    private String businessType;


    /**
     * 版本id
     */
    private Long specificationId;

    /**
     * 排序
     */
    private Integer sort;

    /**
     * 冻结原因
     */
    private String freezeReason;

    /**
     * 冻结状态：0-未冻结,1-已冻结,2-取消冻结
     */
    private Integer freezeStatus;

    /**
     * 答复逻辑：json字符串
     */
    private String logicData;

    /**
     * 是否在列表中展示
     */
    private Boolean listShow;

    /**
     * 背景地址
     */
    private String backgroundUrl;

    /**
     * Target URL（可选，外链或跳转目标；持久化默认空串，与库表 NOT NULL DEFAULT '' 一致）
     */
    @Size(max = 512, message = "Target URL 长度不能超过 512 个字符")
    private String targetUrl;

    /**
     * 封面图地址（可选；持久化默认空串，与库表 NOT NULL DEFAULT '' 一致）
     */
    @Size(max = 512, message = "封面图 URL 长度不能超过 512 个字符")
    private String coverUrl;

    /**
     * 介绍页地址（可选；持久化默认空串，与库表 NOT NULL DEFAULT '' 一致）
     */
    @Size(max = 512, message = "介绍页 URL 长度不能超过 512 个字符")
    private String introduceUrl;

    /**
     * 搜索规则,需提前在search中配置
     */
    private Integer searchRule;
    /**
     * 度小美=0(默认)，度小宇=1，度逍遥（基础）=3，度丫丫=4
     */
    private Integer voice;

    /**
     * voice code
     */
    private String voiceCode;

    /**
     * dify app key
     */
    private String appKey;

    /**
     * 消息链路：0-智农通 1-chatbot自有
     */
    private Byte messageLink;
    /**
     * 知识库类型：1-自定义知识库,2-ragflow
     */
    private Integer knowledgeType;

    /**
     * 是否展示caption
     */
    private Boolean captionShow;
    /**
     * 系统id
     */
    private Integer systemId;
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

    @Serial
    private static final long serialVersionUID = 1L;
    /**
     * kimi 上传文件id
     */
    private String fileId;

    /**
     * 当前语言代码（不持久化，用于返回）
     */
    @JsonIgnore
    private String currentLanguage;

    /**
     * 多语言数据（不持久化）
     */
    @JsonIgnore
    private Map<String, Object> i18nData;

}