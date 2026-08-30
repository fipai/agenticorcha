package com.nxin.chatbot.mcp.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.mcp.domain.param.McpCredentialsParam;
import com.nxin.chatbot.mcp.domain.param.McpServerConfigParam;
import com.nxin.chatbot.mcp.domain.param.McpToolCallParam;
import com.nxin.chatbot.mcp.service.McpInvokeService;
import com.nxin.chatbot.mcp.service.McpServerConfigService;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;

/**
 * 管理端：企业/平台 MCP 服务注册（复刻 WeKnora mcp-services，归属改为 enterprise_id）。
 */
@RestController
@RequestMapping("/api/manage/v1/mcp")
@Slf4j
public class McpServerManageController extends BaseController {

    @Resource
    private McpServerConfigService mcpServerConfigService;
    @Resource
    private McpInvokeService mcpInvokeService;

    @PostMapping("/add")
    public SysResult<?> add(@RequestBody McpServerConfigParam param) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} 创建 MCP: {}", boId, param);
        return mcpServerConfigService.create(boId, param);
    }

    @PutMapping("/update")
    public SysResult<?> update(@RequestBody McpServerConfigParam param) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} 更新 MCP id={}", boId, param == null ? null : param.getId());
        return mcpServerConfigService.update(boId, param);
    }

    @DeleteMapping("/{id}/delete")
    public SysResult<?> delete(@PathVariable("id") Long id) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} 删除 MCP id={}", boId, id);
        return mcpServerConfigService.delete(boId, id);
    }

    @GetMapping("/{id}")
    public SysResult<?> detail(@PathVariable("id") Long id) {
        getLoginUserBoId();
        return mcpServerConfigService.getById(id);
    }

    /**
     * 列表：传 enterpriseId 时返回本企业 + 平台(0)；不传则返回全部。
     */
    @GetMapping("/list")
    public SysResult<?> list(McpServerConfigParam param) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} 查询 MCP list enterpriseId={}", boId,
                param == null ? null : param.getEnterpriseId());
        return mcpServerConfigService.list(param);
    }

    @PutMapping("/{id}/credentials")
    public SysResult<?> updateCredentials(@PathVariable("id") Long id,
                                          @RequestBody McpCredentialsParam credentials) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} 更新 MCP 凭据 id={}", boId, id);
        return mcpServerConfigService.updateCredentials(boId, id, credentials);
    }

    @DeleteMapping("/{id}/credentials/{field}")
    public SysResult<?> clearCredential(@PathVariable("id") Long id,
                                        @PathVariable("field") String field) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} 清除 MCP 凭据 id={} field={}", boId, id, field);
        return mcpServerConfigService.clearCredential(boId, id, field);
    }

    /**
     * 测试连接：initialize + tools/list，返回 success/message/tools。
     */
    @PostMapping("/{id}/test")
    public SysResult<?> testConnection(@PathVariable("id") Long id) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} MCP test id={}", boId, id);
        return mcpInvokeService.testConnection(id);
    }

    /**
     * 调用已注册 MCP：initialize + tools/list（使用库内凭据）。
     */
    @GetMapping("/{id}/tools")
    public SysResult<?> listTools(@PathVariable("id") Long id) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} MCP tools/list id={}", boId, id);
        return mcpInvokeService.listTools(id);
    }

    /**
     * 按名称 tools/list（本企业未命中则回落平台 0）。name 为英文稳定标识。
     */
    @GetMapping("/name/{name}/tools")
    public SysResult<?> listToolsByName(@PathVariable("name") String name,
                                        @RequestParam(value = "enterpriseId", required = false) Long enterpriseId) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} MCP tools/list name={} enterpriseId={}", boId, name, enterpriseId);
        return mcpInvokeService.listToolsByName(enterpriseId, name);
    }

    /**
     * @deprecated 请改用 /name/{name}/tools；别名仅为展示字段，查找不稳定。
     */
    @Deprecated
    @GetMapping("/alias/{alias}/tools")
    public SysResult<?> listToolsByAlias(@PathVariable("alias") String alias,
                                         @RequestParam(value = "enterpriseId", required = false) Long enterpriseId) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} MCP tools/list alias={} enterpriseId={}", boId, alias, enterpriseId);
        return mcpInvokeService.listToolsByAlias(enterpriseId, alias);
    }

    /**
     * 调用已注册 MCP：tools/call 取数。
     */
    @PostMapping("/{id}/call")
    public SysResult<?> callTool(@PathVariable("id") Long id, @RequestBody McpToolCallParam param) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} MCP tools/call id={} tool={}", boId, id, param == null ? null : param.getName());
        return mcpInvokeService.callTool(id, param);
    }

    @PostMapping("/name/{name}/call")
    public SysResult<?> callToolByName(@PathVariable("name") String name,
                                       @RequestParam(value = "enterpriseId", required = false) Long enterpriseId,
                                       @RequestBody McpToolCallParam param) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} MCP tools/call name={} tool={}", boId, name, param == null ? null : param.getName());
        return mcpInvokeService.callToolByName(enterpriseId, name, param);
    }

    /**
     * @deprecated 请改用 /name/{name}/call
     */
    @Deprecated
    @PostMapping("/alias/{alias}/call")
    public SysResult<?> callToolByAlias(@PathVariable("alias") String alias,
                                        @RequestParam(value = "enterpriseId", required = false) Long enterpriseId,
                                        @RequestBody McpToolCallParam param) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} MCP tools/call alias={} tool={}", boId, alias, param == null ? null : param.getName());
        return mcpInvokeService.callToolByAlias(enterpriseId, alias, param);
    }
}
