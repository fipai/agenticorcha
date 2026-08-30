package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.enterprise.support.EnterpriseBindingScopeSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.chatbot.mcp.domain.param.McpCredentialsParam;
import com.nxin.chatbot.mcp.domain.param.McpHumanBindingParam;
import com.nxin.chatbot.mcp.domain.param.McpServerConfigParam;
import com.nxin.chatbot.mcp.service.McpHumanBindingService;
import com.nxin.chatbot.mcp.service.McpInvokeService;
import com.nxin.chatbot.mcp.service.McpServerConfigService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 企业端 MCP 服务 + 数字人绑定。
 */
@RestController
@RequestMapping("/api/ent/v1/mcp/")
public class EnterpriseMcpController extends EnterpriseBaseController {

    @Resource
    private McpServerConfigService mcpServerConfigService;
    @Resource
    private McpInvokeService mcpInvokeService;
    @Resource
    private McpHumanBindingService mcpHumanBindingService;
    @Resource
    private EnterpriseBindingScopeSupport bindingScopeSupport;

    @GetMapping("list")
    public SysResult<?> list(HttpServletRequest request, McpServerConfigParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        if (param == null) {
            param = new McpServerConfigParam();
        }
        param.setEnterpriseId(org.enterpriseId());
        return mcpServerConfigService.list(param);
    }

    @PostMapping("list")
    public SysResult<?> listPost(HttpServletRequest request, @RequestBody(required = false) McpServerConfigParam param) {
        return list(request, param);
    }

    @GetMapping("{id}")
    public SysResult<?> detail(HttpServletRequest request, @PathVariable("id") Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        bindingScopeSupport.assertMcpReadable(id, org);
        return mcpServerConfigService.getById(id);
    }

    @PostMapping("add")
    public SysResult<?> add(HttpServletRequest request, @RequestBody McpServerConfigParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        if (param != null) {
            param.setEnterpriseId(org.enterpriseId());
        }
        return mcpServerConfigService.create(boId, param);
    }

    @PutMapping("update")
    public SysResult<?> update(HttpServletRequest request, @RequestBody McpServerConfigParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        if (param != null) {
            bindingScopeSupport.assertMcpOwned(param.getId(), org);
            param.setEnterpriseId(org.enterpriseId());
        }
        return mcpServerConfigService.update(boId, param);
    }

    @DeleteMapping("{id}/delete")
    public SysResult<?> delete(HttpServletRequest request, @PathVariable("id") Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        bindingScopeSupport.assertMcpOwned(id, org);
        return mcpServerConfigService.delete(boId, id);
    }

    @PutMapping("{id}/credentials")
    public SysResult<?> credentials(HttpServletRequest request, @PathVariable("id") Long id,
        @RequestBody McpCredentialsParam credentials) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        bindingScopeSupport.assertMcpOwned(id, org);
        return mcpServerConfigService.updateCredentials(boId, id, credentials);
    }

    @GetMapping("{id}/tools")
    public SysResult<?> tools(HttpServletRequest request, @PathVariable("id") Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        bindingScopeSupport.assertMcpReadable(id, org);
        return mcpInvokeService.listTools(id);
    }

    @PostMapping("{id}/test")
    public SysResult<?> test(HttpServletRequest request, @PathVariable("id") Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        bindingScopeSupport.assertMcpReadable(id, org);
        return mcpInvokeService.testConnection(id);
    }

    @GetMapping("human/info")
    public SysResult<?> humanInfo(HttpServletRequest request, @RequestParam("humanId") Long humanId) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        return mcpHumanBindingService.listByHumanId(humanId);
    }

    @GetMapping("human/{humanId}/available")
    public SysResult<?> available(HttpServletRequest request, @PathVariable("humanId") Long humanId) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        return mcpHumanBindingService.listAvailableForHuman(humanId);
    }

    @PostMapping("human/{humanId}/add")
    public SysResult<?> bind(HttpServletRequest request, @PathVariable("humanId") Long humanId,
        @RequestBody(required = false) McpHumanBindingParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        if (param == null) {
            param = new McpHumanBindingParam();
        }
        param.setHumanId(humanId);
        return mcpHumanBindingService.bind(boId, param);
    }

    @DeleteMapping("human/{humanId}/del")
    public SysResult<?> unbind(HttpServletRequest request, @PathVariable("humanId") Long humanId,
        @RequestBody(required = false) McpHumanBindingParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MCP);
        bindingScopeSupport.assertHumanOwned(humanId, org);
        Long mcpServerId = param == null ? null : param.getMcpServerId();
        return mcpHumanBindingService.unbind(boId, humanId, mcpServerId);
    }
}
