package com.fip.chatbot.enterprise.controller;

import com.fip.chatbot.digital.domain.DigitalKnowledge;
import com.fip.chatbot.digital.domain.KnowledgeBase;
import com.fip.chatbot.digital.service.DigitalHumanKnowledgeService;
import com.fip.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.fip.chatbot.enterprise.support.EnterpriseBindingScopeSupport;
import com.fip.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.fip.chatbot.enterprise.support.EnterpriseOrgContext;
import com.fip.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 企业端知识库目录 + 数字人绑定。
 */
@RestController
@RequestMapping("/api/ent/v1/knowledge/")
public class EnterpriseKnowledgeController extends EnterpriseBaseController {

    @Resource
    private DigitalHumanKnowledgeService digitalHumanKnowledgeService;

    @Resource
    private EnterpriseBindingScopeSupport bindingScopeSupport;

    @PostMapping({"base/pageList", "list"})
    public SysResult<?> pageList(HttpServletRequest request, @RequestBody(required = false) KnowledgeBase body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_KNOWLEDGE);
        KnowledgeBase query = body != null ? body : new KnowledgeBase();
        query.setEnterpriseId(bindingScopeSupport.enterpriseIdString(org));
        return digitalHumanKnowledgeService.getKnowledgePageList(query);
    }

    @PostMapping("base/add")
    public SysResult<?> add(HttpServletRequest request, @RequestBody KnowledgeBase knowledgeBase) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_KNOWLEDGE);
        String userName = requireLoginUserName();
        if (knowledgeBase.getBaseType() == null) {
            return SysResult.fail("baseType 不能为空！");
        }
        knowledgeBase.setEnterpriseId(bindingScopeSupport.enterpriseIdString(org));
        knowledgeBase.setCreateBy(boId);
        knowledgeBase.setUpdateBy(boId);
        knowledgeBase.setCreateName(userName);
        knowledgeBase.setUpdateName(userName);
        return digitalHumanKnowledgeService.addKnowledgeBase(knowledgeBase);
    }

    @PutMapping("base/edit")
    public SysResult<?> edit(HttpServletRequest request, @RequestBody KnowledgeBase knowledgeBase) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_KNOWLEDGE);
        if (knowledgeBase != null && knowledgeBase.getKnowledgeId() != null) {
            bindingScopeSupport.assertKnowledgeOwned(knowledgeBase.getKnowledgeId(), org);
        }
        knowledgeBase.setUpdateBy(boId);
        knowledgeBase.setUpdateName(requireLoginUserName());
        knowledgeBase.setEnterpriseId(bindingScopeSupport.enterpriseIdString(org));
        return digitalHumanKnowledgeService.updateKnowledgeBase(knowledgeBase);
    }

    @DeleteMapping("base/del")
    public SysResult<?> del(HttpServletRequest request, @RequestBody KnowledgeBase knowledgeBase) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_KNOWLEDGE);
        if (knowledgeBase != null && knowledgeBase.getKnowledgeId() != null) {
            bindingScopeSupport.assertKnowledgeOwned(knowledgeBase.getKnowledgeId(), org);
        }
        knowledgeBase.setUpdateBy(boId);
        knowledgeBase.setUpdateName(requireLoginUserName());
        return digitalHumanKnowledgeService.deleteKnowledgeBase(boId, knowledgeBase);
    }

    @GetMapping("human/info")
    public SysResult<?> humanInfo(HttpServletRequest request, @RequestParam("humanId") Long humanId) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_KNOWLEDGE);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        return digitalHumanKnowledgeService.getKnowledgeBaseInfo(humanId);
    }

    @PostMapping("human/{humanId}/add")
    public SysResult<?> humanAdd(HttpServletRequest request, @PathVariable("humanId") Long humanId,
        @RequestBody DigitalKnowledge digitalKnowledge) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_KNOWLEDGE);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        digitalKnowledge.setHumanId(humanId);
        digitalKnowledge.setCreateBy(boId);
        digitalKnowledge.setUpdateBy(boId);
        return digitalHumanKnowledgeService.addHumanKnowledge(digitalKnowledge);
    }

    @DeleteMapping("human/{humanId}/del")
    public SysResult<?> humanDel(HttpServletRequest request, @PathVariable("humanId") Long humanId,
        @RequestBody KnowledgeBase knowledgeBase) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_KNOWLEDGE);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        return digitalHumanKnowledgeService.deleteHumanKnowledge(knowledgeBase, humanId);
    }

    @DeleteMapping("human/cache/del")
    public SysResult<?> humanCacheDel(HttpServletRequest request, @RequestParam("humanId") Long humanId) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_KNOWLEDGE);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        digitalHumanKnowledgeService.deleteKnowledgeApiCache(humanId);
        return SysResult.success("删除缓存成功！");
    }
}
