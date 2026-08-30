package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.enterprise.support.EnterpriseContextResolver;
import com.nxin.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Map;

/**
 * 企业端 Controller 基类：解析集团/企业/厂级业务环境（对齐 tool-auth）。
 */
public abstract class EnterpriseBaseController extends BaseController {

    @Resource
    protected EnterpriseContextResolver enterpriseContextResolver;
    @Resource
    protected EnterpriseMenuPermissionSupport enterpriseMenuPermissionSupport;

    protected EnterpriseOrgContext requireOrgContext(HttpServletRequest request, EnterpriseBizEnvParam bodyEnv) {
        return enterpriseContextResolver.resolveRequired(request, bodyEnv);
    }

    protected EnterpriseOrgContext requireOrgContext(HttpServletRequest request, Map<String, Object> params) {
        return enterpriseContextResolver.resolveRequired(request, enterpriseContextResolver.fromMap(params));
    }

    protected Long requireLoginBoId(HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            throw new com.nxin.chatbot.enterprise.support.EnterpriseForbiddenException("未登录或登录已失效");
        }
        return boId;
    }

    protected String requireLoginUserName() {
        UserVo user = getCasLoginUser();
        if (user == null) {
            throw new com.nxin.chatbot.enterprise.support.EnterpriseForbiddenException("未登录或登录已失效");
        }
        return org.apache.commons.lang3.StringUtils.isBlank(user.getName())
            ? user.getLoginName() : user.getName();
    }

    /** A-06：校验当前登录人具备 aisi 菜单权限码 */
    protected void requirePermi(Long boId, EnterpriseOrgContext org, String permission) {
        enterpriseMenuPermissionSupport.requirePermi(boId, org, permission);
    }
}
