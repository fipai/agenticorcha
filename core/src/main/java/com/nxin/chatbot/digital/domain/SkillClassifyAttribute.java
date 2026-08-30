package com.nxin.chatbot.digital.domain;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * skill_classify_attribute
 * @author 
 */
@Data
public class SkillClassifyAttribute implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 技能id
     */
    private Long detailId;

    /**
     * 分类等级 默认：1
     */
    private Integer level;

    /**
     * 分类名称
     */
    private String classifyName;

    /**
     * 创建人
     */
    private Long createBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新人
     */
    private Long updateBy;

    /**
     * 更新时间
     */
    private Date updateTime;

    private Boolean status;

    private static final long serialVersionUID = 1L;
}