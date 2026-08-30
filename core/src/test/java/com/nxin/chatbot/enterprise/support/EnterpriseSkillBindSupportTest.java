package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.enterprise.param.EnterpriseBindSkillParam;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class EnterpriseSkillBindSupportTest {

    @Test
    void resolveFunctionDetailId_prefersIdThenFunctionId() {
        EnterpriseBindSkillParam param = new EnterpriseBindSkillParam();
        param.setFunctionId(20L);
        Assertions.assertEquals(20L, param.resolveFunctionDetailId());
        param.setId(10L);
        Assertions.assertEquals(10L, param.resolveFunctionDetailId());
    }

    @Test
    void rejectReason_nullSkill() {
        Assertions.assertEquals("技能不存在", EnterpriseSkillBindSupport.rejectReason(null));
    }

    @Test
    void rejectReason_notEnterpriseOwner() {
        FunctionDetail skill = skill(ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM, FunctionDetailStateEnum.PUBLISHED.getCode());
        Assertions.assertEquals("只能绑定本企业技能", EnterpriseSkillBindSupport.rejectReason(skill));
    }

    @Test
    void rejectReason_unpublished() {
        FunctionDetail skill = skill(ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE,
            FunctionDetailStateEnum.DEVELOPING.getCode());
        Assertions.assertEquals("未发布技能不能绑定", EnterpriseSkillBindSupport.rejectReason(skill));
    }

    @Test
    void rejectReason_publishedEnterpriseOk() {
        FunctionDetail skill = skill(ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE,
            FunctionDetailStateEnum.PUBLISHED.getCode());
        Assertions.assertNull(EnterpriseSkillBindSupport.rejectReason(skill));
    }

    private static FunctionDetail skill(int ownerType, int state) {
        FunctionDetail detail = new FunctionDetail();
        detail.setOwnerType(ownerType);
        detail.setState(state);
        return detail;
    }
}
