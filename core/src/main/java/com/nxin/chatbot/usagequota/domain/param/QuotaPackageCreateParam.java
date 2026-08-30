package com.nxin.chatbot.usagequota.domain.param;

import lombok.Data;

import java.util.Date;

/**
 * 新建配额包 + TOTAL 配置行。
 */
@Data
public class QuotaPackageCreateParam {
    private Long productActivationId;
    /** REQUEST / TOKEN */
    private String scheme;
    /** 可选；默认 max(existing)+10 或 100 */
    private Integer priority;
    /** null=永久 */
    private Date validUntil;
    /** PLATFORM / PURCHASE / TRIAL；默认 PLATFORM */
    private String source;
    private String externalOrderNo;
    private String remark;
    /** TOTAL 硬上限 */
    private Long limitValue;
    private Long softLimit;
    /** REJECT / NOTIFY_ONLY */
    private String policyOnExceed;
    private Boolean enabled;
}
