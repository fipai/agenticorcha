package com.nxin.chatbot.enterprise.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.SkillSaveRequest;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.digital.service.function.FunctionPortalCreateService;
import com.nxin.chatbot.digital.service.function.ManageStandardSkillCreateService;
import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.enterprise.support.EnterpriseBindingScopeSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseForbiddenException;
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
 * 企业端技能（领域 function_detail）。
 */
@RestController
@RequestMapping("/api/ent/v1/skill/")
public class EnterpriseSkillController extends EnterpriseBaseController {

    @Resource
    private FunctionDetailService functionDetailService;
    @Resource
    private EnterpriseBindingScopeSupport bindingScopeSupport;
    @Resource
    private ManageStandardSkillCreateService manageStandardSkillCreateService;
    @Resource
    private FunctionPortalCreateService functionPortalCreateService;

    @PostMapping({"pageList", "list"})
    public SysResult<?> pageList(HttpServletRequest request, @RequestBody(required = false) FunctionDetailParam body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        FunctionDetailParam param = body != null ? body : new FunctionDetailParam();
        param.setEnterpriseId(org.enterpriseId());
        param.setGroupOrgId(org.groupId());
        param.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE);
        return functionDetailService.getManageFunctionDetailPageList(param, boId, getCookie(request));
    }

    @GetMapping("{id}/info")
    public SysResult<?> info(HttpServletRequest request, @PathVariable("id") Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        bindingScopeSupport.assertSkillOwned(id, org);
        return functionDetailService.detail(id, boId);
    }

    @PostMapping("insert")
    public SysResult<?> insert(HttpServletRequest request, @RequestBody FunctionDetailParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        return SysResult.fail("请使用标准技能创建接口 /api/ent/v1/skill/standard/saveAndUpdate");
    }

    @PostMapping("update")
    public SysResult<?> update(HttpServletRequest request, @RequestBody FunctionDetailParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        if (param != null) {
            bindingScopeSupport.assertSkillOwned(param.getId(), org);
            param.setEnterpriseId(org.enterpriseId());
            param.setGroupOrgId(org.groupId());
        }
        return functionDetailService.updateFunction(param, boId);
    }

    @PutMapping("updateStatus")
    public SysResult<?> updateStatus(HttpServletRequest request, @RequestBody FunctionDetail body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        if (body != null) {
            bindingScopeSupport.assertSkillOwned(body.getId(), org);
        }
        return functionDetailService.updateFunctionStatus(body, boId);
    }

    @DeleteMapping("{code}/delete")
    public SysResult<?> delete(HttpServletRequest request, @PathVariable("code") String code) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        bindingScopeSupport.assertSkillOwnedByCode(code, org);
        return functionDetailService.deleteFunction(code, boId);
    }

    @GetMapping("category/options")
    public SysResult<?> categoryOptions(HttpServletRequest request) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        return SysResult.success(FunctionCategoryEnum.getList());
    }

    @GetMapping("standard/create-permissions")
    public SysResult<?> standardCreatePermissions(HttpServletRequest request) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        return SysResult.success();
    }

    @PostMapping({"standard/saveAndUpdate", "standard/assist/saveAndUpdate"})
    public SysResult<?> standardSaveAndUpdate(HttpServletRequest request, @RequestBody SkillSaveRequest body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        return manageStandardSkillCreateService.saveOrUpdateForEnterprise(
            body, boId, org.enterpriseId(), org.groupId());
    }

    @GetMapping({"standard/detail/{code}", "standard/assist/detail/{code}"})
    public SysResult<?> standardDetail(HttpServletRequest request, @PathVariable("code") String code) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        FunctionDetail owned = bindingScopeSupport.assertSkillOwnedByCode(code, org);
        if (!ConstantsSystem.isFunctionOwnerEnterprise(owned.getOwnerType())) {
            throw new EnterpriseForbiddenException("只能查看本企业技能");
        }
        return SysResult.success(manageStandardSkillCreateService.getDetailByCode(code));
    }

    @PostMapping("standard/publish")
    public SysResult<?> standardPublish(HttpServletRequest request, @RequestBody(required = false) SkillSaveRequest body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_SKILL);
        String code = body != null ? body.getCode() : null;
        FunctionDetail owned = bindingScopeSupport.assertSkillOwnedByCode(code, org);
        if (!ConstantsSystem.isFunctionOwnerEnterprise(owned.getOwnerType())) {
            throw new EnterpriseForbiddenException("只能发布本企业技能");
        }
        return functionPortalCreateService.publishSkill(code, boId, new JSONObject());
    }
}
