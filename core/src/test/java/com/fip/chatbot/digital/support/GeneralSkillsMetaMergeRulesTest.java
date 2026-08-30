package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 同名消解：个人 > 企业 > 系统。
 */
class GeneralSkillsMetaMergeRulesTest {

    @Test
    void keepsUserOverEnterpriseOverSystem() {
        FunctionSkillMetaInfo user = meta(10L, "weather", ConstantsSystem.FUNCTION_OWNER_TYPE_USER);
        FunctionSkillMetaInfo ent = meta(20L, "weather", ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE);
        FunctionSkillMetaInfo sys = meta(30L, "weather", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM);
        List<FunctionSkillMetaInfo> out = GeneralSkillsMetaMergeRules.resolveByEnglishName(List.of(sys, ent, user));
        Assertions.assertEquals(1, out.size());
        Assertions.assertEquals(10L, out.get(0).getFunctionId());
    }

    @Test
    void keepsEnterpriseOverSystem() {
        FunctionSkillMetaInfo ent = meta(20L, "weather", ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE);
        FunctionSkillMetaInfo sys = meta(30L, "weather", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM);
        List<FunctionSkillMetaInfo> out = GeneralSkillsMetaMergeRules.resolveByEnglishName(List.of(sys, ent));
        Assertions.assertEquals(20L, out.get(0).getFunctionId());
    }

    private static FunctionSkillMetaInfo meta(Long functionId, String englishName, int ownerType) {
        FunctionSkillMetaInfo info = new FunctionSkillMetaInfo();
        info.setFunctionId(functionId);
        info.setSkillEnglishName(englishName);
        info.setOwnerType(ownerType);
        return info;
    }
}
