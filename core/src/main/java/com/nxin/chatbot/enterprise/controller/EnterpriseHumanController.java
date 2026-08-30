package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.param.DigitalHumanChannelSaveParam;
import com.nxin.chatbot.digital.domain.param.HumanAppearanceParam;
import com.nxin.chatbot.digital.enums.DigitalHumanChannelFeatureEnum;
import com.nxin.chatbot.digital.service.DigitalFunctionService;
import com.nxin.chatbot.digital.service.DigitalHumanChannelService;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.digital.service.VoiceService;
import com.nxin.chatbot.enterprise.param.EnterpriseBindSkillParam;
import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.enterprise.param.EnterpriseHumanInitParam;
import com.nxin.chatbot.enterprise.service.EnterpriseHumanService;
import com.nxin.chatbot.enterprise.support.EnterpriseBindingScopeSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseForbiddenException;
import com.nxin.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.chatbot.enterprise.support.EnterpriseSkillBindSupport;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 企业端：数字人管理（含详情子资源）。业务环境取自 {@code X-Biz-Env-Token}。
 */
@RestController
@RequestMapping("/api/ent/v1/human/")
public class EnterpriseHumanController extends EnterpriseBaseController {

    private static final Logger log = LoggerFactory.getLogger(EnterpriseHumanController.class);

    @Resource
    private EnterpriseHumanService enterpriseHumanService;
    @Resource
    private EnterpriseBindingScopeSupport bindingScopeSupport;
    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private DigitalHumanChannelService digitalHumanChannelService;
    @Resource
    private DigitalFunctionService digitalFunctionService;
    @Resource
    private VoiceService voiceService;

    @PostMapping("list")
    public SysResult<?> list(HttpServletRequest request, @RequestBody(required = false) DigitalHuman body) {
        DigitalHuman query = body != null ? body : new DigitalHuman();
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        return enterpriseHumanService.list(query, org, boId);
    }

    @GetMapping("{id}/info")
    public SysResult<?> info(HttpServletRequest request, @PathVariable Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        return enterpriseHumanService.info(id, org);
    }

    @PutMapping("update")
    public SysResult<?> update(HttpServletRequest request, @RequestBody DigitalHuman digitalHuman) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        String userName = requireLoginUserName();
        try {
            return enterpriseHumanService.update(digitalHuman, org, boId, userName);
        } catch (EnterpriseForbiddenException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("企业端编辑数字人异常", e);
            return SysResult.fail("编辑数字人异常");
        }
    }

    @PostMapping("add")
    public SysResult<?> add() {
        throw new EnterpriseForbiddenException("企业端禁止新增数字人，请使用开通初始化");
    }

    @PostMapping("delete")
    public SysResult<?> delete(HttpServletRequest request, @RequestBody List<Long> ids) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        if (ids == null || ids.isEmpty()) {
            return SysResult.fail("ids 不能为空");
        }
        for (Long id : ids) {
            if (id != null) {
                bindingScopeSupport.assertHumanOwned(id, org);
            }
        }
        return digitalHumanService.deleteDigitalHuman(ids, boId, requireLoginUserName());
    }

    @PostMapping("init")
    public SysResult<?> init(HttpServletRequest request,
        @RequestBody(required = false) EnterpriseHumanInitParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, param != null ? param : new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        String userName = requireLoginUserName();
        String name = param != null ? param.getName() : null;
        try {
            return enterpriseHumanService.init(org, name, boId, userName);
        } catch (RuntimeException e) {
            log.error("企业端初始化数字人异常, org={}", org, e);
            return SysResult.fail("初始化数字人异常");
        }
    }

    // ---------- 形象声音 ----------

    @GetMapping("{id}/appearance/info")
    public SysResult<?> appearanceInfo(HttpServletRequest request, @PathVariable Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        bindingScopeSupport.assertHumanOwned(id, org);
        return SysResult.success(digitalHumanService.getHumanManageAppearance(id));
    }

    @PostMapping("updateAppearance")
    public SysResult<?> updateAppearance(HttpServletRequest request, @RequestBody HumanAppearanceParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        if (param == null || param.getHumanId() == null) {
            return SysResult.fail("humanId 不能为空");
        }
        bindingScopeSupport.assertHumanOwned(param.getHumanId(), org);
        return digitalHumanService.addOrUpdateHumanAppearance(param, boId);
    }

    @GetMapping("all/voiceConfig")
    public SysResult<?> voiceConfig(HttpServletRequest request) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        return SysResult.success(voiceService.selectAllVoiceConfig());
    }

    // ---------- 通道 ----------

    @GetMapping("channel/feature/options")
    public SysResult<?> channelFeatureOptions(HttpServletRequest request) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        return SysResult.success(DigitalHumanChannelFeatureEnum.toOptionList());
    }

    @GetMapping("{id}/channel/list")
    public SysResult<?> channelList(HttpServletRequest request, @PathVariable Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        bindingScopeSupport.assertHumanOwned(id, org);
        return SysResult.success(digitalHumanChannelService.listByHumanId(id));
    }

    @PostMapping("{id}/channel/save")
    public SysResult<?> channelSave(HttpServletRequest request, @PathVariable Long id,
        @RequestBody DigitalHumanChannelSaveParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        bindingScopeSupport.assertHumanOwned(id, org);
        return digitalHumanChannelService.saveChannels(id, param, boId);
    }

    @PutMapping("knowledge/update")
    public SysResult<?> knowledgeTypeUpdate(HttpServletRequest request, @RequestBody DigitalHuman digitalHuman) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        String userName = requireLoginUserName();
        if (digitalHuman == null || digitalHuman.getId() == null) {
            return SysResult.fail("数字人 id 不能为空");
        }
        bindingScopeSupport.assertHumanOwned(digitalHuman.getId(), org);
        if (digitalHuman.getParams() == null) {
            digitalHuman.setParams(new java.util.HashMap<>(4));
        }
        digitalHuman.getParams().put("userId", boId);
        digitalHuman.getParams().put("userName", userName);
        return digitalHumanService.updateDigitalHumanKnowledgeType(digitalHuman);
    }

    // ---------- 技能绑定 ----------

    @GetMapping("skill/info")
    public SysResult<?> skillInfo(HttpServletRequest request, @RequestParam("humanId") Long humanId) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        return digitalFunctionService.getHumanFunctionInfo(humanId);
    }

    @PostMapping("{humanId}/skill/add")
    public SysResult<?> skillAdd(HttpServletRequest request, @PathVariable Long humanId,
        @RequestBody EnterpriseBindSkillParam body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        if (body == null) {
            return SysResult.fail("技能 id 不能为空");
        }
        Long skillPk = body.resolveFunctionDetailId();
        FunctionDetail skill = bindingScopeSupport.assertSkillOwned(skillPk, org);
        String reject = EnterpriseSkillBindSupport.rejectReason(skill);
        if (reject != null) {
            return SysResult.fail(reject);
        }
        DigitalFunction digitalFunction = new DigitalFunction();
        digitalFunction.setHumanId(humanId);
        digitalFunction.setId(skill.getId());
        digitalFunction.setCreateBy(boId);
        digitalFunction.setUpdateBy(boId);
        return digitalFunctionService.addHumanFunction(digitalFunction);
    }

    @DeleteMapping("{humanId}/skill/del")
    public SysResult<?> skillDel(HttpServletRequest request, @PathVariable Long humanId,
        @RequestBody DigitalFunction digitalFunction) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        digitalFunction.setHumanId(humanId);
        return digitalFunctionService.deleteHumanFunction(digitalFunction);
    }

    @DeleteMapping("{humanId}/skill/cache")
    public SysResult<?> skillCache(HttpServletRequest request, @PathVariable Long humanId) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_HUMAN);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        digitalFunctionService.deleteFunctionApiCache(humanId);
        return SysResult.success(boId);
    }
}
