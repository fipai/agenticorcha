package com.nxin.chatbot.common.utils.moderation;

import lombok.Getter;

/**
 * 用户内容审核结果。
 */
@Getter
public class ModerationResult {

    private final boolean needFilter;
    private final String riskLevel;
    private final String filterCategories;
    private final String filterReason;
    private final String matchedKeywords;
    private final int riskScore;

    public ModerationResult(boolean needFilter, String riskLevel, String filterCategories,
                            String filterReason, String matchedKeywords, int riskScore) {
        this.needFilter = needFilter;
        this.riskLevel = riskLevel;
        this.filterCategories = filterCategories == null ? "" : filterCategories;
        this.filterReason = filterReason == null ? "" : filterReason;
        this.matchedKeywords = matchedKeywords == null ? "" : matchedKeywords;
        this.riskScore = riskScore;
    }

    @Override
    public String toString() {
        return "ModerationResult{needFilter=" + needFilter
                + ", riskLevel='" + riskLevel + '\''
                + ", riskScore=" + riskScore
                + ", filterCategories='" + filterCategories + '\''
                + ", filterReason='" + filterReason + '\''
                + ", matchedKeywords='" + matchedKeywords + '\''
                + '}';
    }
}
