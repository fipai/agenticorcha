package com.nxin.chatbot.usagequota.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * org_usage_quota_config — 配额行
 */
@Data
public class OrgUsageQuotaConfig implements Serializable {

    private Long id;
    /** 兼容旧链路：关联 org_usage_activation.id；新包行可与 packageId 同值 */
    private Long activationId;
    /** 关联 org_usage_quota_package.id；0=未迁移旧行 */
    private Long packageId;
    private String scopeType;
    private String scopeId;
    private String metricType;
    private String windowKind;
    private Long limitValue;
    private Long softLimit;
    private String policyOnExceed;
    private Boolean enabled;
    private Long createBy;
    private Long updateBy;
    private Date createTime;
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
