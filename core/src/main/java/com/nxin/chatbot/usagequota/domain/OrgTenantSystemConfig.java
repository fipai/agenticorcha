package com.nxin.chatbot.usagequota.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * org_tenant_system_config — 租户系统配置
 */
@Data
public class OrgTenantSystemConfig implements Serializable {

    private Long id;
    private Long productActivationId;
    private String scopeType;
    private String scopeId;
    private String permissionMode;
    private String authMode;
    private String datahubMode;
    private String metricsMode;
    private String kbEngine;
    private String dataSpaceId;
    private String attrSwitchesJson;
    private String humanInitStatus;
    private Long humanId;
    private String remark;
    private Long createBy;
    private Long updateBy;
    private Date createTime;
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
