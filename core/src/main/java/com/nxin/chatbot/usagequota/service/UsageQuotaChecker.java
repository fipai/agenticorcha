package com.nxin.chatbot.usagequota.service;

import com.nxin.chatbot.usagequota.domain.vo.UsageQuotaCheckResult;

/**
 * 配置 → 热路径校验/扣减 → 管理端读已用量 闭环。
 */
public interface UsageQuotaChecker {

    /**
     * 提问前：Token 硬限预检 + 请求次数瀑布预占（Redis INCR）。
     */
    UsageQuotaCheckResult checkAndConsumeRequest(String enterpriseId, String groupId);

    /**
     * Token 事后累加（按包优先级瀑布写入）；不中断当次回复。
     */
    void recordTokenUsage(String enterpriseId, String groupId, long tokenDelta);

    /**
     * 读某包某指标已用量（关闭包也可读，历史保留）。
     */
    long getPackageUsed(Long packageId, String metricType);
}
