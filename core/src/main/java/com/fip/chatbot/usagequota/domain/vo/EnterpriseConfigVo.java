package com.nxin.chatbot.usagequota.domain.vo;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.usagequota.domain.OrgProductActivation;
import com.nxin.chatbot.usagequota.domain.OrgUsageQuotaConfig;
import lombok.Data;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 企业配置输出：权限 / 数字人 / 属性开关 / 配额用量 / 开通记录。
 */
@Data
public class EnterpriseConfigVo {

    private Long productActivationId;
    private String scopeType;
    private String scopeId;
    private String scopeName;
    private String parentGroupId;

    /** legacy / data-space */
    private String permissionMode;
    private String authMode;
    private String datahubMode;
    private String metricsMode;
    private String kbEngine;

    private String humanInitStatus;
    private Long humanId;
    /** 初始化数字人 code */
    private String humanCode;
    private String humanName;

    /** 解析后的属性开关 */
    private JSONObject attrSwitches;

    /** 是否启用配额（旧版 true，新版 false） */
    private boolean quotaEnabled;

    private List<QuotaUsageItem> quotaUsages = new ArrayList<>();

    /** 多配额包列表（含 TOTAL 配置与 Redis 已用量；关闭包仍返回历史 used） */
    private List<QuotaPackageVo> quotaPackages = new ArrayList<>();

    private Date activatedAt;
    private String externalOrderNo;
    private String productCode;
    private String productName;
    private Integer status;
    private String quotaGrantStatus;

    /** 同作用域开通记录（含历史） */
    private List<OrgProductActivation> activationRecords = new ArrayList<>();

    @Data
    public static class QuotaUsageItem {
        private String metricType;
        private String windowKind;
        private Long limitValue;
        private Long softLimit;
        private String policyOnExceed;
        private Boolean enabled;
        /** 当前已用量；控额 Checker 未挂载前为 0 */
        private Long usedValue;
        private Long remainValue;

        public static QuotaUsageItem from(OrgUsageQuotaConfig cfg, long used) {
            QuotaUsageItem item = new QuotaUsageItem();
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
