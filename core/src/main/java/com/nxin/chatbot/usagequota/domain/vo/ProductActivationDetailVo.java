package com.nxin.chatbot.usagequota.domain.vo;

import com.nxin.chatbot.usagequota.domain.OrgProductActivation;
import com.nxin.chatbot.usagequota.domain.OrgTenantSystemConfig;
import com.nxin.chatbot.usagequota.domain.OrgUsageActivation;
import com.nxin.chatbot.usagequota.domain.OrgUsageQuotaConfig;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class ProductActivationDetailVo extends OrgProductActivation {
    private OrgUsageActivation usageActivation;
    private List<OrgUsageQuotaConfig> quotaConfigs;
    private OrgTenantSystemConfig systemConfig;
}
