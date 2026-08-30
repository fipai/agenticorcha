package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 企业端模型配置（只读选用，来自通道 modelName）。
 */
@RestController
@RequestMapping("/api/ent/v1/model/")
public class EnterpriseModelController extends EnterpriseBaseController {

    @Resource
    private BotChannelService botChannelService;

    @PostMapping("list")
    public SysResult<?> listPost(HttpServletRequest request, @RequestBody(required = false) BotChannel body) {
        return list(request, body);
    }

    @GetMapping("list")
    public SysResult<?> listGet(HttpServletRequest request) {
        return list(request, null);
    }

    private SysResult<?> list(HttpServletRequest request, BotChannel body) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_MODEL);
        BotChannel query = body != null ? body : new BotChannel();
        query.setEnterpriseId(org.enterpriseId());
        SysResult<?> result = botChannelService.getBotChannelSampleList(query);
        if (result == null || result.isFail() || !(result.getData() instanceof List<?> raw)) {
            return result != null ? result : SysResult.success(List.of());
        }
        Map<String, Map<String, Object>> dedup = new LinkedHashMap<>();
        for (Object item : raw) {
            if (!(item instanceof BotChannel ch)) {
                continue;
            }
            String modelName = ch.getModelName();
            if (StringUtils.isBlank(modelName)) {
                continue;
            }
            dedup.computeIfAbsent(modelName, key -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("modelName", key);
                row.put("channelId", ch.getBotId());
                row.put("channelName", ch.getName());
                return row;
            });
        }
        return SysResult.success(new ArrayList<>(dedup.values()));
    }
}
