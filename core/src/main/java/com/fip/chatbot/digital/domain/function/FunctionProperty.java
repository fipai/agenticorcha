package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

import lombok.Data;

/**
 * 功能属性表
 * function_property
 */
@Data
public class FunctionProperty implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 功能id
     */
    private Long functionId;

    /**
     * 是否免费使用
     */
    private Boolean freeUse;

    /**
     * 常用问题
     */
    private String frequentQuestions;

    /**
     * 介绍
     */
    private String introduce;

    /**
     * 技能标准流程（Markdown 正文）
     */
    private String processDesc;

    /**
     * 标准版 SKILL.md frontmatter 的 description（从 process_desc 的 base64 tar 解析）
     */
    private String skillMdDescription;

    /**
     * 业务分类code
     */
    private String businessTypeCode;

    /**
     * 技能卡左上角角标展示文案；空串表示不展示（运营自由输入，长度见 {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_PROPERTY_SHOWCASE_BADGE_TEXT_MAX_LEN}）
     */
    private String showcaseBadgeText;

    /**
     * 是否进入门户「推荐技能」区：false 否，true 是
     */
    private Boolean isRecommended;

    /**
     * 推荐位刷新时间；推荐列表按此字段倒序
     */
    private Date recommendUpdateTime;

    /**
     * 虚拟展示订阅数（后台维护，非真实订阅）
     */
    private Integer virtualNum;

    /**
     * 欢迎语
     */
    private String greeting;

    /**
     * 技能执行类型 1:顺序执行 2:并行执行
     */
    private Integer skillExecuteType;

    /**
     * 扩展字段
     */
    private String ex;


    /**
     * 更新人id
     */
    private Long updateBy;

    /**
     * 更新时间
     */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = -8065700751437699876L;
}
