package com.nxin.chatbot.digital.domain;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 技能关联关系
 * skill_relation
 */
@Data
public class SkillRelation implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 技能id
     */
    private Long skillId;

    /**
     * 关联的关系主键id
     */
    private Long relationId;

    /**
     * 关联关系类型 1：首页分类 
     */
    private Integer relationType;

    /**
     * 创建人id
     */
    private Long createBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新人id
     */
    private Long updateBy;

    /**
     * 更新时间
     */
    private Date updateTime;

    private static final long serialVersionUID = 1L;
}