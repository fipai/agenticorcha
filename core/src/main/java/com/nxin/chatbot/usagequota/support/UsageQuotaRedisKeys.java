package com.nxin.chatbot.usagequota.support;

/**
 * 配额包用量 Redis Key。
 * <p>按<strong>包 ID</strong>分桶，关闭包不参与校验但仍保留计数（历史用量可查）。
 */
public final class UsageQuotaRedisKeys {

    private UsageQuotaRedisKeys() {
    }

    /**
     * {@code usagequota:pkg:{packageId}:{metric}:TOTAL}
     */
    public static String packageUsedKey(Long packageId, String metricType) {
        return "usagequota:pkg:" + packageId + ":" + metricType + ":TOTAL";
    }
}
