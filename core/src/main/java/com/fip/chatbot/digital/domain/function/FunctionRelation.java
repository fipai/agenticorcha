package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 功能关联关系
 * function_relation
 */
@Data
public class FunctionRelation implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 功能id
     */
    private Long functionId;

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

    @Serial
    private static final long serialVersionUID = -6925635456080485227L;
}