package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.usagequota.domain.vo.EnterpriseConfigVo;
import com.nxin.common.entity.SysResult;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 企业端控额只读面板：从开通配置映射为 overview 结构。
 */
public final class EnterpriseQuotaOverviewSupport {

    public static final String STATUS_OK = "OK";
    public static final String STATUS_QUOTA_DISABLED = "QUOTA_DISABLED";
    public static final String STATUS_NO_ACTIVATION = "NO_ACTIVATION";

    private EnterpriseQuotaOverviewSupport() {
    }

    public static Map<String, Object> fromConfig(EnterpriseOrgContext org, SysResult<?> configResult) {
        Map<String, Object> data = new HashMap<>(16);
        data.put("enterpriseId", org == null ? null : org.enterpriseId());
        data.put("groupId", org == null ? null : org.groupId());
        if (configResult == null || !configResult.isSuccess()) {
            data.put("status", STATUS_NO_ACTIVATION);
            data.put("quotaEnabled", false);
            data.put("message", configResult == null ? "开通配置不可用" : configResult.getMsg());
            data.put("quotaUsages", Collections.emptyList());
            data.put("quotaPackages", Collections.emptyList());
            return data;
        }
        Object raw = configResult.getData();
        if (!(raw instanceof EnterpriseConfigVo vo)) {
            data.put("status", STATUS_NO_ACTIVATION);
            data.put("quotaEnabled", false);
            data.put("message", "开通配置格式异常");
            data.put("quotaUsages", Collections.emptyList());
            data.put("quotaPackages", Collections.emptyList());
            return data;
        }
        data.put("productActivationId", vo.getProductActivationId());
        data.put("scopeType", vo.getScopeType());
        data.put("scopeId", vo.getScopeId());
        data.put("quotaGrantStatus", vo.getQuotaGrantStatus());
        data.put("quotaEnabled", vo.isQuotaEnabled());
        data.put("quotaUsages", vo.getQuotaUsages() == null ? Collections.emptyList() : vo.getQuotaUsages());
        data.put("quotaPackages", vo.getQuotaPackages() == null ? Collections.emptyList() : vo.getQuotaPackages());
        if (!vo.isQuotaEnabled()) {
            data.put("status", STATUS_QUOTA_DISABLED);
            data.put("message", "当前开通未启用控额，请联系平台");
            return data;
        }
        data.put("status", STATUS_OK);
        data.put("message", "ok");
        return data;
    }
}
