package com.nxin.chatbot.usagequota.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * org_usage_activation — 用量控额开通主档
 */
@Data
public class OrgUsageActivation implements Serializable {

    private Long id;
    private Long productActivationId;
    private String scopeType;
    private String scopeId;
    private String scopeName;
    private String parentGroupId;
    private String productCode;
    private String externalOrderNo;
    private Integer status;
    private String remark;
    private Long activatedBy;
    private String activatedByName;
    private Date activatedAt;
    private Long createBy;
    private Long updateBy;
    private Date createTime;
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
