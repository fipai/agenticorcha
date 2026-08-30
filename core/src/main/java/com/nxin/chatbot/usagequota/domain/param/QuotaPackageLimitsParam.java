package com.nxin.chatbot.usagequota.domain.param;

import lombok.Data;

/**
 * 仅更新配额包 TOTAL 限额行（禁止改 scheme）。
 */
@Data
public class QuotaPackageLimitsParam {
    private Long limitValue;
    private Long softLimit;
    private String policyOnExceed;
    private Boolean enabled;
}
