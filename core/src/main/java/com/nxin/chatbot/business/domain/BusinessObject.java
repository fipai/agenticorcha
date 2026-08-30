package com.nxin.chatbot.business.domain;

import java.io.Serializable;
import java.util.Date;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 业务类型对象
 * business_object
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class BusinessObject extends PageInfo implements Serializable {
    /**
     * ID
     */
    private Long id;

    /**
     * 业务对象id 比如报表的id
     */
    private String objectId;

    /**
     * 业务对象名称
     */
    private String objectName;

    /**
     * 业务类型 1:报表
     */
    private Integer objectType;


    /**
     * 内容节点
     */
    private String contentDom;

    /**
     * 分析思路
     */
    private String analysisMethod;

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

    private static final long serialVersionUID = 1L;
}