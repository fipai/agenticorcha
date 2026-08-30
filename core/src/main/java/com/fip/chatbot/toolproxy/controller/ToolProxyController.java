package com.nxin.chatbot.toolproxy.controller;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.digital.dao.SkillDetailDao;
import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.toolauth.domain.ToolAuthSession;
import com.nxin.chatbot.toolauth.service.ToolAuthTokenService;
import com.nxin.chatbot.toolproxy.adapter.ToolProxyExecutor;
import com.nxin.chatbot.toolproxy.config.ToolGatewayProperties;
import com.nxin.chatbot.toolproxy.domain.ToolRegistration;
import com.nxin.chatbot.toolproxy.support.ToolProxySupport;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/**
 * Agent 按 skill meta 组装真实 HTTP，URL 指向本网关；不限制 method（跟 meta 走）。
 * 工具解析仅来自管理端 skill_detail.code。
 */
@Slf4j
@RestController
@RequestMapping("/api/tool-proxy/v1/")
public class ToolProxyController {

    @Resource
    private ToolAuthTokenService toolAuthTokenService;
    @Resource
    private ToolGatewayProperties toolGatewayProperties;
    @Resource
    private ToolProxySupport toolProxySupport;
    @Resource
    private ToolProxyExecutor toolProxyExecutor;
    @Resource
    private SkillDetailDao skillDetailDao;

    /**
     * 仅 path 带 toolCode；HTTP method / query / header / body / form 均由 Agent 按 meta 原样带来。
     * path 占位由下游 skill.url 模板 + 注入/采集的 path 桶处理，入口不再用 /** 吃后缀。
     */
    @RequestMapping("invoke/{toolCode}")
    public Object invoke(@PathVariable("toolCode") String toolCode,
                               HttpServletRequest servletRequest,
                               @RequestHeader(value = ToolGatewayProperties.HEADER_TOOL_TOKEN, required = false)
                               String toolTokenHeader) {
        long startMs = System.currentTimeMillis();
        String method = servletRequest == null ? null : servletRequest.getMethod();
        if (!toolGatewayProperties.isEnabled()) {
            log.warn("[tool-proxy] reject disabled, toolCode={}, method={}", toolCode, method);
            return SysResult.fail("tool-proxy 未启用");
        }
        // 1）验 Token（Agent 请求头 X-Tool-Token）
        String token = extractBearerToken(toolTokenHeader);
        ToolAuthSession session = toolAuthTokenService.verifyToken(token);
        if (session == null) {
            log.warn("[tool-proxy] token invalid, toolCode={}, method={}, hasBearer={}",
                    toolCode, method, StringUtils.isNotBlank(token));
            return SysResult.fail(ToolRegistration.ERR_TOKEN_INVALID, "Token 无效或已过期");
        }
        if (StringUtils.isBlank(toolCode)) {
            log.warn("[tool-proxy] blank toolCode, userId={}", session.getUserId());
            return SysResult.fail(ToolRegistration.ERR_PARAM_INVALID, "toolCode 不能为空");
        }
        String code = toolCode.trim();
        audit("[tool-proxy] invoke start, toolCode={}, method={}, userId={}, enterpriseId={}, humanId={}, conversationId={}",
                code, method, session.getUserId(), session.getEnterpriseId(), session.getHumanId(),
                session.getConversationId());
        // 2）按 skill_detail.code 解析工具
        ToolRegistration registration = resolveRegistration(code);
        if (registration == null) {
            log.warn("[tool-proxy] tool not found, toolCode={}, userId={}", code, session.getUserId());
            return SysResult.fail(ToolRegistration.ERR_TOOL_NOT_FOUND, "toolCode 未注册");
        }
        if (session.getAllowedToolCodes() != null && !session.getAllowedToolCodes().isEmpty()
                && !session.getAllowedToolCodes().contains(code)) {
            log.warn("[tool-proxy] forbidden, toolCode={}, userId={}, allowed={}",
                    code, session.getUserId(), session.getAllowedToolCodes());
            return SysResult.fail(ToolRegistration.ERR_FORBIDDEN, "无权限调用该工具");
        }

        Set<String> missingContext = toolProxySupport.validateRequiredContext(registration, session);
        if (!missingContext.isEmpty()) {
            log.warn("[tool-proxy] context missing, toolCode={}, userId={}, missing={}",
                    code, session.getUserId(), missingContext);
            return SysResult.fail(ToolRegistration.ERR_CONTEXT_MISSING,
                    "缺少必要上下文: " + String.join(",", missingContext));
        }
        try {
            // 3）从真实 HTTP 采集 → 剥离身份 → 注入 → 默认值 → 代发
            String skillUrl = resolveSkillUrlForPathCapture(registration);
            ToolProxySupport.Buckets rawBuckets = toolProxySupport.capture(servletRequest, code, skillUrl);
            ToolProxySupport.Buckets stripped = toolProxySupport.stripIdentity(rawBuckets, registration);
            ToolProxySupport.Buckets safe = toolProxySupport.injectFromSession(registration, stripped, session);
            toolProxySupport.applyDefaults(safe, registration.getParameterDefinitions());
            audit("[tool-proxy] buckets ready, toolCode={}, queryKeys={}, headerKeys={}, pathKeys={}, formKeys={}, bodyKeys={}, buckets={}",
                    code, safe.query.keySet(), safe.headers.keySet(), safe.path.keySet(),
                    safe.formData.keySet(), safe.body.keySet(), toolProxySupport.formatBucketsForAudit(safe));
            // 代发成功透传下游 JSON；网关失败仍为 SysResult
            Object result = toolProxyExecutor.invoke(registration, safe, method);
            long costMs = System.currentTimeMillis() - startMs;
            if (result instanceof SysResult<?> sysResult && sysResult.isFail()) {
                log.warn("[tool-proxy] invoke gateway fail, toolCode={}, userId={}, code={}, msg={}, costMs={}",
                        code, session.getUserId(), sysResult.getCode(), sysResult.getMsg(), costMs);
            } else {
                audit("[tool-proxy] invoke ok, toolCode={}, userId={}, costMs={}",
                        code, session.getUserId(), costMs);
            }
            return result;
        } catch (Exception ex) {
            log.error("[tool-proxy] invoke failed, toolCode={}, userId={}, method={}, costMs={}",
                    code, session.getUserId(), method, System.currentTimeMillis() - startMs, ex);
            return SysResult.fail(ToolRegistration.ERR_DOWNSTREAM_FAIL, "下游调用失败");
        }
    }

    private void audit(String pattern, Object... args) {
        if (toolGatewayProperties.isProxyAuditEnabled()) {
            log.info(pattern, args);
        }
    }

    private String resolveSkillUrlForPathCapture(ToolRegistration registration) {
        if (StringUtils.isBlank(registration.getSkillCode())) {
            return null;
        }
        SkillDetail skill = skillDetailDao.selectByCode(registration.getSkillCode());
        return skill == null ? null : skill.getUrl();
    }

    /**
     * 仅从 skill_detail 按 code 加载，并由 in_parameters 推导注入/默认值。
     */
    private ToolRegistration resolveRegistration(String toolCode) {
        SkillDetail skill = skillDetailDao.selectByCode(toolCode);
        if (skill == null) {
            return null;
        }
        ToolRegistration registration = ToolRegistration.builder()
                .toolCode(toolCode)
                .skillCode(toolCode)
                .skillId(skill.getId())
                .adapter(ToolRegistration.AdapterType.HTTP_FORWARD)
                .skillBindable(true)
                .directCallable(true)
                .build();
        JSONArray definitions = JSONArray.parseArray(skill.getInParameters());
        if (definitions == null || definitions.isEmpty()) {
            return registration;
        }
        return toolProxySupport.applyDefinitions(registration, definitions);
    }

    private String extractBearerToken(String toolTokenHeader) {
        if (StringUtils.isBlank(toolTokenHeader) || !toolTokenHeader.startsWith("Bearer ")) {
            return null;
        }
        String token = toolTokenHeader.substring("Bearer ".length()).trim();
        return StringUtils.isBlank(token) ? null : token;
    }
}
