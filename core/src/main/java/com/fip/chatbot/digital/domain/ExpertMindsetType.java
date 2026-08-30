package com.nxin.chatbot.digital.domain;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * expert_mindset_type
 * @author 
 */
@Data
public class ExpertMindsetType implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 分类名称
     */
    private String typeName;

    /**
     * 创建人boId
     */
    private Long createrBoId;

    /**
     * 创建人姓名
     */
    private String createrUserName;

    /**
     * 更新人boId
     */
    private Long updateBoId;

    /**
     * 更新人姓名
     */
    private String updateUserName;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 状态
     */
    private Boolean status;

    private static final long serialVersionUID = 1714288105000L;
}