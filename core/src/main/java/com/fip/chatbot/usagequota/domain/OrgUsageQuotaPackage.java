package com.nxin.chatbot.usagequota.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * org_usage_quota_package — 用量配额包（同作用域可多包并存）
 */
@Data
public class OrgUsageQuotaPackage implements Serializable {

    private Long id;
    private Long productActivationId;
    private String scopeType;
    private String scopeId;
    private String scopeName;
    private String parentGroupId;
    /** REQUEST / TOKEN；创建后不可改 */
    private String scheme;
    /** 数值越小优先级越高 */
    private Integer priority;
    /** 1 有效 / 0 已关闭 */
    private Integer status;
    /** null=永久 */
    private Date validUntil;
    /** PLATFORM / PURCHASE / TRIAL */
    private String source;
    private String externalOrderNo;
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
