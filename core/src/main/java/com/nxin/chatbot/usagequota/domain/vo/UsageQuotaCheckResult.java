package com.nxin.chatbot.usagequota.domain.vo;

import lombok.Data;

/**
 * 用量校验结果。
 */
@Data
public class UsageQuotaCheckResult {

    public static final int CODE_QUOTA_EXCEEDED = 42901;

    private boolean passed = true;
    private boolean notified;
    private boolean rejected;
    private Integer code;
    private String message;
    /** 本次扣减命中的包（可能多个瀑布片段时取首个） */
    private Long hitPackageId;

    public static UsageQuotaCheckResult pass() {
        return new UsageQuotaCheckResult();
    }

    public static UsageQuotaCheckResult passNotify(String message, Long hitPackageId) {
        UsageQuotaCheckResult r = new UsageQuotaCheckResult();
        r.setNotified(true);
        r.setMessage(message);
        r.setHitPackageId(hitPackageId);
        return r;
    }

    public static UsageQuotaCheckResult reject(String message) {
        UsageQuotaCheckResult r = new UsageQuotaCheckResult();
        r.setPassed(false);
        r.setRejected(true);
        r.setCode(CODE_QUOTA_EXCEEDED);
        r.setMessage(message);
        return r;
    }
}
