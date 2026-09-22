package com.fip.chatbot.usagequota.domain.vo;

import com.fip.chatbot.usagequota.domain.OrgProductActivation;
import com.fip.chatbot.usagequota.domain.OrgTenantSystemConfig;
import com.fip.chatbot.usagequota.domain.OrgUsageActivation;
import com.fip.chatbot.usagequota.domain.OrgUsageQuotaConfig;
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
