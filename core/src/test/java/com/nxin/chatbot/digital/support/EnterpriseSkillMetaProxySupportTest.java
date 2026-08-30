package com.nxin.chatbot.digital.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

class EnterpriseSkillMetaProxySupportTest {

    @Test
    void enterpriseSkill_overwritesUrlWithProxyUrl() {
        FunctionSkillMetaInfo ent = meta(ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE,
            "https://down.example/api", "https://proxy.example/invoke/code");
        FunctionSkillMetaInfo sys = meta(ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM,
            "https://down.example/api", "https://proxy.example/invoke/code");
        EnterpriseSkillMetaProxySupport.forceProxyUrlForEnterpriseSkills(List.of(ent, sys));
        Assertions.assertEquals("https://proxy.example/invoke/code",
            ent.getSkillMetaList().getJSONObject(0).getString("url"));
        Assertions.assertEquals("https://down.example/api",
            sys.getSkillMetaList().getJSONObject(0).getString("url"));
    }

    private static FunctionSkillMetaInfo meta(int ownerType, String url, String proxyUrl) {
        FunctionSkillMetaInfo info = new FunctionSkillMetaInfo();
        info.setOwnerType(ownerType);
        JSONObject tool = new JSONObject();
        tool.put("url", url);
        tool.put("proxy_url", proxyUrl);
        JSONArray list = new JSONArray();
        list.add(tool);
        info.setSkillMetaList(list);
        return info;
    }
}
