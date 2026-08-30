package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;

/**
 * 企业端数字人绑技能规则：仅本企业已发布的 ownerType=3 技能。
 */
public final class EnterpriseSkillBindSupport {

    private EnterpriseSkillBindSupport() {
    }

    public static String rejectReason(FunctionDetail skill) {
        if (skill == null) {
            return "技能不存在";
        }
        if (!ConstantsSystem.isFunctionOwnerEnterprise(skill.getOwnerType())) {
            return "只能绑定本企业技能";
        }
        if (!FunctionDetailStateEnum.PUBLISHED.matches(skill.getState())) {
            return "未发布技能不能绑定";
        }
        return null;
    }
}
