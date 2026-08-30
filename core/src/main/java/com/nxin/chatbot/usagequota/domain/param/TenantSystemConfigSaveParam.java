package com.nxin.chatbot.usagequota.domain.param;

import lombok.Data;

@Data
public class TenantSystemConfigSaveParam {
    private Long productActivationId;
    private String permissionMode;
    private String authMode;
    private String datahubMode;
    private String metricsMode;
    private String kbEngine;
    private String dataSpaceId;
    private String attrSwitchesJson;
    private String remark;
    /** true 时尝试初始化企业数字人（仅 ENTERPRISE） */
    private Boolean initHuman;
    private String humanName;
}
