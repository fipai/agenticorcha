package com.nxin.chatbot.mcp.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.mcp.domain.param.McpHumanBindingParam;
import com.nxin.chatbot.mcp.service.McpHumanBindingService;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;

/**
 * 管理端：数字人 ↔ MCP 绑定（对齐 /api/manage/v1/digital/skills、knowledge）。
 */
@RestController
@RequestMapping("/api/manage/v1/digital/mcp")
@Slf4j
public class McpHumanBindingManageController extends BaseController {

    @Resource
    private McpHumanBindingService mcpHumanBindingService;

    @GetMapping("/human/info")
    public SysResult<?> humanInfo(@RequestParam("humanId") Long humanId) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} 查询数字人 MCP 绑定 humanId={}", boId, humanId);
        return mcpHumanBindingService.listByHumanId(humanId);
    }

    @GetMapping("/human/{humanId}/available")
    public SysResult<?> available(@PathVariable("humanId") Long humanId) {
        Long boId = getLoginUserBoId();
        log.info("用户 {} 查询数字人可选 MCP humanId={}", boId, humanId);
        return mcpHumanBindingService.listAvailableForHuman(humanId);
    }

    @PostMapping("/human/{humanId}/add")
    public SysResult<?> bind(@PathVariable("humanId") Long humanId,
                             @RequestBody McpHumanBindingParam param) {
        Long boId = getLoginUserBoId();
        if (param == null) {
            param = new McpHumanBindingParam();
        }
        param.setHumanId(humanId);
        log.info("用户 {} 绑定数字人 MCP humanId={} servers={}",
                boId, humanId, param.getMcpServerIds() != null ? param.getMcpServerIds() : param.getMcpServerId());
        return mcpHumanBindingService.bind(boId, param);
    }

    @DeleteMapping("/human/{humanId}/del")
    public SysResult<?> unbind(@PathVariable("humanId") Long humanId,
                               @RequestBody McpHumanBindingParam param) {
        Long boId = getLoginUserBoId();
        Long mcpServerId = param == null ? null : param.getMcpServerId();
        log.info("用户 {} 解绑数字人 MCP humanId={} mcpServerId={}", boId, humanId, mcpServerId);
        return mcpHumanBindingService.unbind(boId, humanId, mcpServerId);
    }
}
