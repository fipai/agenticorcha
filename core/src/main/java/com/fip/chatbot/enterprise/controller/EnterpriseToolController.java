package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.digital.domain.SkillDetailParam;
import com.nxin.chatbot.digital.service.SkillDetailService;
import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.enterprise.support.EnterpriseBindingScopeSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 企业端工具（领域 skill_detail）。
 */
@RestController
@RequestMapping("/api/ent/v1/tool/")
public class EnterpriseToolController extends EnterpriseBaseController {

    @Resource
    private SkillDetailService skillDetailService;
    @Resource
    private EnterpriseBindingScopeSupport bindingScopeSupport;

    @PostMapping({"pageList", "list"})
    public SysResult<?> pageList(HttpServletRequest request, @RequestBody(required = false) SkillDetailParam body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_TOOL);
        SkillDetailParam param = body != null ? body : new SkillDetailParam();
        param.setEnterpriseId(org.enterpriseId());
        param.setGroupOrgId(org.groupId());
        return skillDetailService.getSkillDetailPageList(param, getCookie(request), boId);
    }

    @GetMapping("{id}/info")
    public SysResult<?> info(HttpServletRequest request, @PathVariable("id") Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_TOOL);
        bindingScopeSupport.assertToolOwned(id, org);
        return skillDetailService.detail(id, boId);
    }

    @PostMapping("insert")
    public SysResult<?> insert(HttpServletRequest request, @RequestBody SkillDetailParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_TOOL);
        if (param != null) {
            param.setEnterpriseId(org.enterpriseId());
            param.setGroupOrgId(org.groupId());
            param.setCreateBy(boId);
            param.setUpdateBy(boId);
            if (param.getAnalyzeOutputExample() == null) {
                param.setAnalyzeOutputExample("");
            }
        }
        return skillDetailService.insertSkill(param, boId);
    }

    @PostMapping("update")
    public SysResult<?> update(HttpServletRequest request, @RequestBody SkillDetailParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_TOOL);
        if (param != null) {
            bindingScopeSupport.assertToolOwned(param.getId(), org);
            param.setEnterpriseId(org.enterpriseId());
            param.setGroupOrgId(org.groupId());
            param.setUpdateBy(boId);
            if (param.getAnalyzeOutputExample() == null) {
                param.setAnalyzeOutputExample("");
            }
        }
        return skillDetailService.updateSkill(param, boId);
    }

    @PutMapping("updateStatus")
    public SysResult<?> updateStatus(HttpServletRequest request, @RequestBody SkillDetailParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_TOOL);
        if (param != null) {
            bindingScopeSupport.assertToolOwned(param.getId(), org);
        }
        return skillDetailService.updateSkillStatus(param, boId);
    }

    @PutMapping("updateSort")
    public SysResult<?> updateSort(HttpServletRequest request, @RequestBody SkillDetailParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_TOOL);
        if (param != null) {
            bindingScopeSupport.assertToolOwned(param.getId(), org);
            param.setUpdateBy(boId);
        }
        return skillDetailService.updateSkillSort(param);
    }

    @DeleteMapping("{id}/delete")
    public SysResult<?> delete(HttpServletRequest request, @PathVariable("id") Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_TOOL);
        bindingScopeSupport.assertToolOwned(id, org);
        return skillDetailService.deleteSkill(id, boId);
    }

    @GetMapping("skillType/options")
    public SysResult<?> skillTypeOptions(HttpServletRequest request) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_TOOL);
        return skillDetailService.selectSkillTypeOptions();
    }
}
