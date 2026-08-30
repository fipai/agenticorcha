package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.enterprise.bizenv.BizEnvSession;
import com.nxin.chatbot.enterprise.bizenv.BizEnvTokenService;
import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.toolproxy.config.ToolGatewayProperties;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 业务环境参数 Token 签发（Home 取集团/企业/厂级 → 服务端补 userId）。
 * <p>企业级菜单后续请求只传 {@link BizEnvTokenService#HEADER_BIZ_ENV_TOKEN}。
 */
@RestController
@RequestMapping("/api/ent/v1/biz-env/")
public class EnterpriseBizEnvController extends BaseController {

    @Resource
    private BizEnvTokenService bizEnvTokenService;

    @Resource
    private ToolGatewayProperties toolGatewayProperties;

    @PostMapping("token")
    public SysResult<?> issueToken(@RequestBody(required = false) EnterpriseBizEnvParam body,
        HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        EnterpriseBizEnvParam env = body != null ? body : new EnterpriseBizEnvParam();
        if (StringUtils.isBlank(env.getEnterpriseId()) || StringUtils.isBlank(env.getGroupId())) {
            return SysResult.fail("enterpriseId、groupId 不能为空（从 Home 获取）");
        }

        BizEnvSession session = new BizEnvSession();
        session.setEnterpriseId(env.getEnterpriseId().trim());
        session.setGroupId(env.getGroupId().trim());
        if (StringUtils.isNotBlank(env.getFactoryId()) && !"0".equals(env.getFactoryId().trim())) {
            session.setFactoryId(env.getFactoryId().trim());
            session.setSystems(env.getSystems());
            session.setFactoryKey(WebhookVo.resolveFactoryKey(env.getSystems(), env.getFactoryId()));
        }

        try {
            String token = bizEnvTokenService.createToken(String.valueOf(boId), session);
            BizEnvSession.TokenResponse response = new BizEnvSession.TokenResponse();
            response.setBizEnvToken(token);
            response.setExpireAt(session.getExpireAt());
            response.setExpiresIn(toolGatewayProperties.getExpireMinutes() * 60L);
            response.setContext(session);
            return SysResult.success(response);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return SysResult.fail(e.getMessage());
        }
    }
}
