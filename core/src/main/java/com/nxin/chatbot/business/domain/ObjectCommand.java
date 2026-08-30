package com.nxin.chatbot.business.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 业务对象的常用指令
 * object_command
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class ObjectCommand extends PageInfo implements Serializable {
    /**
     * ID
     */
    private Long id;

    /**
     * business_object主键id
     */
    private Long businessId;

    /**
     * 指令id
     */
    private Long commandId;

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
    private static final long serialVersionUID = -4031320345567727685L;
}