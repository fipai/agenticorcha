package com.fip.chatbot.usagequota.domain.vo;

import com.fip.chatbot.usagequota.domain.OrgProductActivation;
import com.fip.chatbot.usagequota.domain.OrgTenantSystemConfig;
import com.fip.chatbot.usagequota.domain.OrgUsageActivation;
import com.fip.chatbot.usagequota.domain.OrgUsageQuotaConfig;
import lombok.Data;

import java.util.List;

@Data
public class PrivatizationOpenResult {
    private OrgProductActivation productActivation;
    private OrgUsageActivation usageActivation;
    private List<OrgUsageQuotaConfig> quotaConfigs;
    private OrgTenantSystemConfig systemConfig;
}
