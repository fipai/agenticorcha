package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.enterprise.support.EnterpriseBindingScopeSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseChannelDesensitizeSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 企业端 Agent 通道（轻量选用）。
 */
@RestController
@RequestMapping("/api/ent/v1/agent/")
public class EnterpriseAgentController extends EnterpriseBaseController {

    @Resource
    private BotChannelService botChannelService;
    @Resource
    private EnterpriseBindingScopeSupport bindingScopeSupport;

    @PostMapping({"list", "channel/list"})
    public SysResult<?> list(HttpServletRequest request, @RequestBody(required = false) BotChannel body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_AGENT);
        BotChannel query = body != null ? body : new BotChannel();
        query.setEnterpriseId(org.enterpriseId());
        Map<String, Object> params = query.getParams();
        if (params == null) {
            params = new HashMap<>(4);
            query.setParams(params);
        }
        params.put("userId", boId);
        return botChannelService.getBotChannelList(query);
    }

    @PostMapping("sample/list")
    public SysResult<?> sampleList(HttpServletRequest request, @RequestBody(required = false) BotChannel body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_AGENT);
        BotChannel query = body != null ? body : new BotChannel();
        query.setEnterpriseId(org.enterpriseId());
        return botChannelService.getBotChannelSampleList(query);
    }

    @GetMapping("{id}/info")
    public SysResult<?> info(HttpServletRequest request, @PathVariable("id") Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_AGENT);
        BotChannel channel = bindingScopeSupport.assertChannelOwned(id, org);
        return SysResult.success(EnterpriseChannelDesensitizeSupport.forEnterpriseView(channel));
    }

    @PostMapping({"add", "channel/add"})
    public SysResult<?> add(HttpServletRequest request, @RequestBody BotChannel botChannel) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_AGENT);
        String userName = requireLoginUserName();
        botChannel.setEnterpriseId(org.enterpriseId());
        Map<String, Object> params = botChannel.getParams();
        if (params == null) {
            params = new HashMap<>(4);
            botChannel.setParams(params);
        }
        params.put("userId", boId);
        params.put("userName", userName);
        return botChannelService.addBotChannel(botChannel);
    }

    @PostMapping({"update", "channel/update"})
    public SysResult<?> update(HttpServletRequest request, @RequestBody BotChannel botChannel) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_AGENT);
        if (botChannel != null) {
            bindingScopeSupport.assertChannelOwned(botChannel.getBotId(), org);
        }
        String userName = requireLoginUserName();
        botChannel.setEnterpriseId(org.enterpriseId());
        Map<String, Object> params = botChannel.getParams();
        if (params == null) {
            params = new HashMap<>(4);
            botChannel.setParams(params);
        }
        params.put("userId", boId);
        params.put("userName", userName);
        return botChannelService.updateBotChannel(botChannel);
    }

    @PostMapping("channel/remark")
    public SysResult<?> updateRemark(HttpServletRequest request, @RequestBody BotChannel botChannel) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_AGENT);
        if (botChannel != null) {
            bindingScopeSupport.assertChannelOwned(botChannel.getBotId(), org);
        }
        String userName = requireLoginUserName();
        botChannel.setEnterpriseId(org.enterpriseId());
        Map<String, Object> params = botChannel.getParams();
        if (params == null) {
            params = new HashMap<>(4);
            botChannel.setParams(params);
        }
        params.put("userId", boId);
        params.put("userName", userName);
        return botChannelService.updateBotChannelRemark(botChannel);
    }

    @PostMapping("channel/delete")
    public SysResult<?> deleteChannel(HttpServletRequest request, @RequestBody List<Long> ids) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_AGENT);
        if (ids == null || ids.isEmpty()) {
            return SysResult.fail("ids 不能为空");
        }
        for (Long id : ids) {
            if (id != null) {
                bindingScopeSupport.assertChannelOwned(id, org);
            }
        }
        return botChannelService.deleteBotChannel(ids, boId, requireLoginUserName());
    }
}
