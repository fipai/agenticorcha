package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.List;

import lombok.Data;

/**
 * digital_skills
 * 数字人技能
 *
 * @author
 */
@Data
public class DigitalSkills implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 数字人id
     */
    private Long humanId;

    /**
     * 技能id
     */
    private Long detailId;

    /**
     * 技能关联的策略id(例如关联的api策略id)
     */
    private String strategyId;

    /**
     * 技能类型 1:metabase接口
     */
    private Integer type;

    /**
     * 策略内容(例如: metabase接口guid)
     */
    private String strategyContent;

    /**
     * 技能名称
     */
    private String name;

    /**
     * 技能描述
     */
    private String description;

    /**
     * 备注
     */
    private String remark;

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

    /**
     * 1:正常 0:删除
     */
    private Boolean status;

    /**
     * 技能类型
     */
    private List<Integer> skillTypeList;

    @Serial
    private static final long serialVersionUID = 1696989328000L;
}