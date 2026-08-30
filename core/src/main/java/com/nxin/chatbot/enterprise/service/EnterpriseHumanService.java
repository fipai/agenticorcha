package com.nxin.chatbot.enterprise.service;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.common.entity.SysResult;

/**
 * 企业端数字人：强制企业过滤、禁新增、开通初始化。
 */
public interface EnterpriseHumanService {

    SysResult<?> list(DigitalHuman query, EnterpriseOrgContext org, Long operatorBoId);

    SysResult<?> info(Long id, EnterpriseOrgContext org);

    SysResult<?> update(DigitalHuman digitalHuman, EnterpriseOrgContext org,
        Long operatorBoId, String operatorName);

    /**
     * 按 Apollo 模板数字人 code 为本企业初始化一条数字人；已存在则直接返回（幂等）。
     */
    SysResult<?> init(EnterpriseOrgContext org, String nameOverride,
        Long operatorBoId, String operatorName);
}
