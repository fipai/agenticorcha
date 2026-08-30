package com.nxin.chatbot.system.domain;

import java.io.Serializable;
import java.util.Date;

import lombok.Data;

/**
 * platform_info
 *
 * @author
 */
@Data
public class PlatformInfo implements Serializable {
    /**
     * 平台ID
     */
    private Long id;

    /**
     * 平台名称
     */
    private String name;


    /**
     * code
     */
    private String platformCode;

    /**
     * 状态:1-正常 0-停用
     */
    private Boolean status;

    /**
     * 创建者
     */
    private String createBy;

    /**
     * 更新者
     */
    private String updateBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 备注
     */
    private String remark;

    private static final long serialVersionUID = 1710155040000L;
}