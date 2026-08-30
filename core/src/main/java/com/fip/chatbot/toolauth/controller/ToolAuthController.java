package com.nxin.chatbot.toolauth.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.toolauth.domain.ToolAuthSession;
import com.nxin.chatbot.toolauth.service.ToolAuthTokenService;
import com.nxin.chatbot.toolproxy.config.ToolGatewayProperties;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tool-auth/v1/")
public class ToolAuthController extends BaseController {

    @Resource
    private ToolAuthTokenService toolAuthTokenService;
    @Resource
    private ToolGatewayProperties toolGatewayProperties;

    @PostMapping("token")
    public SysResult<?> issueToken(@RequestBody(required = false) JSONObject body, HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        JSONObject context = body == null ? new JSONObject() : body;
        ToolAuthSession session = new ToolAuthSession();
        session.setUserId(String.valueOf(boId));
        session.setEnterpriseId(context.getString("enterpriseId"));
        session.setGroupId(context.getString("groupId"));
        session.setSystems(context.getInteger("systems"));
        session.setFactoryId(context.getString("factoryId"));
        session.setHumanId(context.getLong("humanId"));
        session.setHumanCode(context.getString("humanCode"));
        session.setConversationId(context.getString("conversationId"));
        session.setActor("api");
        if (session.getSystems() != null && StringUtils.isNotBlank(session.getFactoryId())) {
            session.setFactoryKey(WebhookVo.resolveFactoryKey(session.getSystems(), session.getFactoryId()));
        }
        String token = toolAuthTokenService.createToken(String.valueOf(boId), session);
        ToolAuthSession.TokenResponse response = new ToolAuthSession.TokenResponse();
        response.setToolToken(token);
        response.setExpireAt(session.getExpireAt());
        response.setExpiresIn(toolGatewayProperties.getExpireMinutes() * 60L);
        response.setContext(session);
        return SysResult.success(response);
    }
}
