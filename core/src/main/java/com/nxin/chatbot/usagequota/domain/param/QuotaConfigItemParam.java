package com.nxin.chatbot.usagequota.domain.param;

import lombok.Data;

@Data
public class QuotaConfigItemParam {
    private Long id;
    private String metricType;
    private String windowKind;
    private Long limitValue;
    private Long softLimit;
    private String policyOnExceed;
    private Boolean enabled;
}
