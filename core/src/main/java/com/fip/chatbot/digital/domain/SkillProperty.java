package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 技能属性表
 * skill_property
 */
@Data
public class SkillProperty implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 技能id
     */
    private Long skillId;

    /**
     * 常用问题
     */
    private String frequentQuestions;

    /**
     * 介绍
     */
    private String introduce;

    /**
     * 图像
     */
    private String icon;

    /**
     * 是否展示在技能广场
     */
    private Boolean showInSquare;

    /**
     * 功能管理业务分类code
     */
    private String businessTypeCode;

    /**
     * 权限描述
     */
    private String permissionDescription;

    /**
     * 虚拟使用量
     */
    private Integer virtualNum;

    /**
     * dify token
     */
    private String difyToken;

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
    private static final long serialVersionUID = 2335998058898749723L;
}