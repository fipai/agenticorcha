package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.usagequota.domain.vo.EnterpriseConfigVo;
import com.nxin.common.entity.SysResult;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnterpriseQuotaOverviewSupportTest {

    private final EnterpriseOrgContext org = new EnterpriseOrgContext(1001L, 2002L, null, null, null);

    @Test
    void noActivationWhenConfigFails() {
        Map<String, Object> data = EnterpriseQuotaOverviewSupport.fromConfig(org, SysResult.fail("未开通"));
        assertEquals(EnterpriseQuotaOverviewSupport.STATUS_NO_ACTIVATION, data.get("status"));
        assertFalse((Boolean) data.get("quotaEnabled"));
        assertEquals(1001L, data.get("enterpriseId"));
        assertEquals(2002L, data.get("groupId"));
    }

    @Test
    void quotaDisabledWhenSwitchOff() {
        EnterpriseConfigVo vo = new EnterpriseConfigVo();
        vo.setQuotaEnabled(false);
        vo.setProductActivationId(9L);
        Map<String, Object> data = EnterpriseQuotaOverviewSupport.fromConfig(org, SysResult.success(vo));
        assertEquals(EnterpriseQuotaOverviewSupport.STATUS_QUOTA_DISABLED, data.get("status"));
        assertFalse((Boolean) data.get("quotaEnabled"));
        assertEquals(9L, data.get("productActivationId"));
    }

    @Test
    void okWhenQuotaEnabled() {
        EnterpriseConfigVo vo = new EnterpriseConfigVo();
        vo.setQuotaEnabled(true);
        vo.setScopeType("ENTERPRISE");
        Map<String, Object> data = EnterpriseQuotaOverviewSupport.fromConfig(org, SysResult.success(vo));
        assertEquals(EnterpriseQuotaOverviewSupport.STATUS_OK, data.get("status"));
        assertTrue((Boolean) data.get("quotaEnabled"));
        assertEquals("ENTERPRISE", data.get("scopeType"));
    }
}
