package com.nxin.chatbot.usagequota.domain.vo;

import com.nxin.chatbot.usagequota.domain.OrgUsageQuotaConfig;
import com.nxin.chatbot.usagequota.domain.OrgUsageQuotaPackage;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Quota package VO with TOTAL config rows and Redis used values.
 */
@Data
public class QuotaPackageVo {

    private Long id;
    private Long productActivationId;
    private String scopeType;
    private String scopeId;
    private String scopeName;
    private String parentGroupId;
    private String scheme;
    private Integer priority;
    private Integer status;
    private Date validUntil;
    private String source;
    private String externalOrderNo;
    private String remark;
    private Long activatedBy;
    private String activatedByName;
    private Date activatedAt;
    private Date createTime;
    private Date updateTime;

    private List<ConfigUsageItem> configs = new ArrayList<>();

    public static QuotaPackageVo from(OrgUsageQuotaPackage pkg, List<OrgUsageQuotaConfig> configs) {
        QuotaPackageVo vo = new QuotaPackageVo();
        BeanUtils.copyProperties(pkg, vo);
        List<ConfigUsageItem> items = new ArrayList<>();
        if (configs != null) {
            for (OrgUsageQuotaConfig cfg : configs) {
                items.add(ConfigUsageItem.from(cfg, 0L));
            }
        }
        vo.setConfigs(items);
        return vo;
    }

    @Data
    public static class ConfigUsageItem {
        private Long id;
        private Long packageId;
        private String metricType;
        private String windowKind;
        private Long limitValue;
        private Long softLimit;
        private String policyOnExceed;
        private Boolean enabled;
        private Long usedValue;
        private Long remainValue;

        public static ConfigUsageItem from(OrgUsageQuotaConfig cfg, long used) {
            ConfigUsageItem item = new ConfigUsageItem();
            item.setId(cfg.getId());
            item.setPackageId(cfg.getPackageId());
            item.setMetricType(cfg.getMetricType());
            item.setWindowKind(cfg.getWindowKind());
            item.setLimitValue(cfg.getLimitValue());
            item.setSoftLimit(cfg.getSoftLimit());
            item.setPolicyOnExceed(cfg.getPolicyOnExceed());
            item.setEnabled(cfg.getEnabled());
            item.setUsedValue(used);
            long limit = cfg.getLimitValue() == null ? 0L : cfg.getLimitValue();
            item.setRemainValue(Math.max(0L, limit - used));
            return item;
        }
    }
}