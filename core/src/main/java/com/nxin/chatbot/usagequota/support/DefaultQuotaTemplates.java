package com.nxin.chatbot.usagequota.support;

import com.nxin.chatbot.usagequota.UsageQuotaConstants;
import com.nxin.chatbot.usagequota.domain.OrgUsageQuotaConfig;
import com.nxin.chatbot.usagequota.domain.param.QuotaConfigItemParam;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 试用默认配额模板（控额设计 §4.4）。
 */
public final class DefaultQuotaTemplates {

    private DefaultQuotaTemplates() {
    }

    public static List<QuotaConfigItemParam> trialDefaults() {
        List<QuotaConfigItemParam> list = new ArrayList<>(6);
        // 总额（累计不重置）优先；日/月为辅助控速
        list.add(item(UsageQuotaConstants.METRIC_REQUEST_COUNT, UsageQuotaConstants.WINDOW_TOTAL, 100_000L, 80_000L));
        list.add(item(UsageQuotaConstants.METRIC_TOKEN_TOTAL, UsageQuotaConstants.WINDOW_TOTAL, 500_000_000L, 400_000_000L));
        list.add(item(UsageQuotaConstants.METRIC_REQUEST_COUNT, UsageQuotaConstants.WINDOW_DAY, 1000L, 800L));
        list.add(item(UsageQuotaConstants.METRIC_REQUEST_COUNT, UsageQuotaConstants.WINDOW_MONTH, 20000L, 16000L));
        list.add(item(UsageQuotaConstants.METRIC_TOKEN_TOTAL, UsageQuotaConstants.WINDOW_DAY, 5_000_000L, 4_000_000L));
        list.add(item(UsageQuotaConstants.METRIC_TOKEN_TOTAL, UsageQuotaConstants.WINDOW_MONTH, 100_000_000L, 80_000_000L));
        return list;
    }

    public static OrgUsageQuotaConfig toEntity(QuotaConfigItemParam item, Long activationId,
                                               String scopeType, String scopeId, Long operatorBoId, Date now) {
        return toEntity(item, activationId, 0L, scopeType, scopeId, operatorBoId, now);
    }

    public static OrgUsageQuotaConfig toEntity(QuotaConfigItemParam item, Long activationId, Long packageId,
                                               String scopeType, String scopeId, Long operatorBoId, Date now) {
        OrgUsageQuotaConfig cfg = new OrgUsageQuotaConfig();
        cfg.setActivationId(activationId);
        cfg.setPackageId(packageId == null ? 0L : packageId);
        cfg.setScopeType(scopeType);
        cfg.setScopeId(scopeId);
        cfg.setMetricType(item.getMetricType());
        cfg.setWindowKind(item.getWindowKind());
        cfg.setLimitValue(item.getLimitValue());
        cfg.setSoftLimit(item.getSoftLimit());
        cfg.setPolicyOnExceed(item.getPolicyOnExceed() == null
            ? UsageQuotaConstants.POLICY_REJECT : item.getPolicyOnExceed());
        cfg.setEnabled(item.getEnabled() == null || item.getEnabled());
        cfg.setCreateBy(operatorBoId);
        cfg.setUpdateBy(operatorBoId);
        cfg.setCreateTime(now);
        cfg.setUpdateTime(now);
        return cfg;
    }

    private static QuotaConfigItemParam item(String metric, String window, long hard, long soft) {
        QuotaConfigItemParam p = new QuotaConfigItemParam();
        p.setMetricType(metric);
        p.setWindowKind(window);
        p.setLimitValue(hard);
        p.setSoftLimit(soft);
        p.setPolicyOnExceed(UsageQuotaConstants.POLICY_REJECT);
        p.setEnabled(true);
        return p;
    }
}
