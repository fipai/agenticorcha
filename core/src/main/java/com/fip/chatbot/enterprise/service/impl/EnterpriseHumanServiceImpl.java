package com.nxin.chatbot.enterprise.service.impl;

import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.enterprise.EnterpriseConstants;
import com.nxin.chatbot.enterprise.service.EnterpriseHumanService;
import com.nxin.chatbot.enterprise.support.EnterpriseForbiddenException;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 企业端数字人：组合调用 {@link DigitalHumanService}，企业规则留在本层。
 */
@Service
public class EnterpriseHumanServiceImpl implements EnterpriseHumanService {

    private static final Logger log = LoggerFactory.getLogger(EnterpriseHumanServiceImpl.class);

    @Resource
    private DigitalHumanService digitalHumanService;

    @Resource
    private DigitalHumanDao digitalHumanDao;

    @Override
    public SysResult<?> list(DigitalHuman query, EnterpriseOrgContext org, Long operatorBoId) {
        if (query == null) {
            query = new DigitalHuman();
        }
        query.setEnterpriseId(org.enterpriseId());
        putOrgParams(query, org, operatorBoId, null);
        return digitalHumanService.getManageDigitalHumanList(query);
    }

    @Override
    public SysResult<?> info(Long id, EnterpriseOrgContext org) {
        if (id == null) {
            return SysResult.fail("数字人 id 不能为空");
        }
        DigitalHuman human = digitalHumanService.getHumanOfManage(id);
        assertOwned(human, org.enterpriseId());
        log.debug("enterprise human info, id={}, org={}", id, org);
        return SysResult.success(human);
    }

    @Override
    public SysResult<?> update(DigitalHuman digitalHuman, EnterpriseOrgContext org,
        Long operatorBoId, String operatorName) {
        if (digitalHuman == null || digitalHuman.getId() == null) {
            return SysResult.fail("数字人 id 不能为空");
        }
        DigitalHuman exist = digitalHumanDao.selectByPrimaryKey(digitalHuman.getId());
        assertOwned(exist, org.enterpriseId());

        // C-02：仅允许企业端基础信息白名单字段，避免篡改隐藏属性
        DigitalHuman patch = new DigitalHuman();
        patch.setId(exist.getId());
        patch.setName(digitalHuman.getName());
        patch.setSummary(digitalHuman.getSummary());
        patch.setGreetings(digitalHuman.getGreetings());
        patch.setDefinition(digitalHuman.getDefinition());
        patch.setAccountId(digitalHuman.getAccountId());
        patch.setGroupIds(digitalHuman.getGroupIds());
        // 形象并入基础信息时可一并提交
        if (StringUtils.isNotBlank(digitalHuman.getPortraitUrl())) {
            patch.setPortraitUrl(digitalHuman.getPortraitUrl());
        }
        if (digitalHuman.getVoice() != null) {
            patch.setVoice(digitalHuman.getVoice());
        }
        if (StringUtils.isNotBlank(digitalHuman.getVoiceCode())) {
            patch.setVoiceCode(digitalHuman.getVoiceCode());
        }
        patch.setEnterpriseId(org.enterpriseId());
        putOrgParams(patch, org, operatorBoId, operatorName);
        return digitalHumanService.updateDigitalHuman(patch);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> init(EnterpriseOrgContext org, String nameOverride,
        Long operatorBoId, String operatorName) {
        Long enterpriseId = org.enterpriseId();
        DigitalHuman probe = new DigitalHuman();
        probe.setEnterpriseId(enterpriseId);
        probe.setPageNum(1);
        probe.setPageSize(1);
        int existCount = digitalHumanDao.getDigitalHumanListCountTotal(probe);
        if (existCount > 0) {
            List<DigitalHuman> list = digitalHumanDao.getDigitalHumanList(probe);
            log.info("enterprise human init idempotent hit, org={}, humanId={}",
                org, list.isEmpty() ? null : list.getFirst().getId());
            return SysResult.success(list.isEmpty() ? null : list.getFirst());
        }

        String templateCode = ConfigService.getAppConfig()
            .getProperty(EnterpriseConstants.APOLLO_TEMPLATE_HUMAN_CODE,
                EnterpriseConstants.DEFAULT_TEMPLATE_HUMAN_CODE);
        DigitalHuman template = digitalHumanDao.selectByCode(templateCode);
        if (template == null) {
            return SysResult.fail("模板数字人不存在，请检查 Apollo 配置 "
                + EnterpriseConstants.APOLLO_TEMPLATE_HUMAN_CODE + "=" + templateCode);
        }

        DigitalHuman neu = new DigitalHuman();
        neu.setEnterpriseId(enterpriseId);
        neu.setName(StringUtils.isNotBlank(nameOverride) ? nameOverride.trim() : template.getName());
        neu.setType(template.getType() != null ? template.getType() : (byte) 1);
        neu.setRoleType(template.getRoleType());
        neu.setBotId(0L);
        neu.setModelName(template.getModelName());
        neu.setScenario(template.getScenario());
        neu.setTemperature(template.getTemperature());
        neu.setFlowReply(template.getFlowReply());
        neu.setSummary(template.getSummary());
        neu.setPortraitUrl(template.getPortraitUrl());
        neu.setImageType(template.getImageType());
        neu.setImageUrl(template.getImageUrl());
        neu.setPictureUrl(template.getPictureUrl());
        neu.setWebVirtualImgUrl(template.getWebVirtualImgUrl());
        neu.setAppVirtualImgUrl(template.getAppVirtualImgUrl());
        neu.setPushImgUrl(template.getPushImgUrl());
        neu.setGreetings(template.getGreetings());
        neu.setDefinition(template.getDefinition());
        neu.setAccountId(0L);
        neu.setBusinessType(template.getBusinessType());
        neu.setListShow(template.getListShow());
        neu.setBackgroundUrl(template.getBackgroundUrl());
        neu.setTargetUrl(template.getTargetUrl());
        neu.setCoverUrl(template.getCoverUrl());
        neu.setIntroduceUrl(template.getIntroduceUrl());
        neu.setSearchRule(template.getSearchRule());
        neu.setVoice(template.getVoice());
        neu.setVoiceCode(template.getVoiceCode());
        neu.setMessageLink(template.getMessageLink());
        neu.setKnowledgeType(template.getKnowledgeType());
        neu.setCaptionShow(template.getCaptionShow());
        neu.setSystemId(template.getSystemId());
        putOrgParams(neu, org, operatorBoId, operatorName);

        SysResult<?> addResult = digitalHumanService.addDigitalHuman(neu);
        if (addResult == null || addResult.isFail()) {
            return addResult != null ? addResult : SysResult.fail("初始化数字人失败");
        }
        if (neu.getId() != null) {
            return SysResult.success(digitalHumanService.getHumanOfManage(neu.getId()));
        }
        List<DigitalHuman> created = digitalHumanDao.getDigitalHumanList(probe);
        return SysResult.success(created.isEmpty() ? null : created.getFirst());
    }

    private static void putOrgParams(DigitalHuman human, EnterpriseOrgContext org,
        Long operatorBoId, String operatorName) {
        Map<String, Object> params = human.getParams();
        if (params == null) {
            params = new HashMap<>(12);
            human.setParams(params);
        }
        params.put(EnterpriseConstants.PARAM_ENTERPRISE_ID, org.enterpriseId());
        params.put(EnterpriseConstants.PARAM_GROUP_ID, org.groupId());
        if (StringUtils.isNotBlank(org.factoryId())) {
            params.put(EnterpriseConstants.PARAM_FACTORY_ID, org.factoryId());
        }
        if (org.systems() != null) {
            params.put(EnterpriseConstants.PARAM_SYSTEMS, org.systems());
        }
        if (StringUtils.isNotBlank(org.factoryKey())) {
            params.put(EnterpriseConstants.PARAM_FACTORY_KEY, org.factoryKey());
        }
        Map<String, Object> bizEnv = new HashMap<>(8);
        bizEnv.put(EnterpriseConstants.PARAM_ENTERPRISE_ID, org.enterpriseId());
        bizEnv.put(EnterpriseConstants.PARAM_GROUP_ID, org.groupId());
        if (StringUtils.isNotBlank(org.factoryId())) {
            bizEnv.put(EnterpriseConstants.PARAM_FACTORY_ID, org.factoryId());
        }
        if (org.systems() != null) {
            bizEnv.put(EnterpriseConstants.PARAM_SYSTEMS, org.systems());
        }
        if (StringUtils.isNotBlank(org.factoryKey())) {
            bizEnv.put(EnterpriseConstants.PARAM_FACTORY_KEY, org.factoryKey());
        }
        params.put(EnterpriseConstants.BODY_BIZ_ENV, bizEnv);
        if (operatorBoId != null) {
            params.put("userId", operatorBoId);
        }
        if (operatorName != null) {
            params.put("userName", operatorName);
        }
    }

    private void assertOwned(DigitalHuman human, Long enterpriseId) {
        if (human == null) {
            throw new EnterpriseForbiddenException("数字人不存在或无权访问");
        }
        if (!Objects.equals(human.getEnterpriseId(), enterpriseId)) {
            throw new EnterpriseForbiddenException("无权访问其他企业数字人");
        }
    }
}
