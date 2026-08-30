package com.nxin.chatbot.toolproxy.config;

import com.nxin.chatbot.common.constants.RedisConstants;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Tool Auth + Proxy 统一配置：issuer/audience/TTL/路径前缀等固定在类内；
 * 密钥与开关走 Apollo（或环境变量）。proxy_url 基址复用 {@code local.domain}。
 */
@Data
@Component
@ConfigurationProperties(prefix = "chatbot.tool")
public class ToolGatewayProperties {

    /** Proxy 入口路径前缀（固定）= 此前缀 + skill_detail.code */
    public static final String INVOKE_PATH_PREFIX = "/api/tool-proxy/v1/invoke/";

    /** Controller 映射前缀（与 {@link #INVOKE_PATH_PREFIX} 一致，不含末尾工具 code） */
    public static final String API_BASE_PATH = "/api/tool-proxy/v1/";

    /**
     * Agent / webhook 调用 Proxy 时携带 toolToken 的请求头（非标准 Authorization，避免与下游鉴权冲突）。
     * 取值格式：{@code Bearer <toolToken>}。
     */
    public static final String HEADER_TOOL_TOKEN = "X-Tool-Token";

    /** JWT issuer（固定） */
    public static final String DEFAULT_ISSUER = "chatbot-tool-auth";

    /** JWT audience（固定） */
    public static final String DEFAULT_AUDIENCE = "tool-gateway";

    /** Token 默认有效期分钟（固定） */
    public static final int DEFAULT_EXPIRE_MINUTES = 120;

    /**
     * 总开关：同时控制 toolToken 签发/验签与 Proxy invoke。
     * 不影响 meta 是否下发 proxy_url（有 code + local.domain 即写）。
     */
    private boolean enabled = true;

    private Auth auth = new Auth();

    private Proxy proxy = new Proxy();

    /** 与项目其它回调一致，用作 meta.proxy_url 绝对基址 */
    @Value("${local.domain:}")
    private String localDomain;

    public String getAuthSecret() {
        return auth.getSecret();
    }

    public int getExpireMinutes() {
        return DEFAULT_EXPIRE_MINUTES;
    }

    public String getIssuer() {
        return DEFAULT_ISSUER;
    }

    public String getAudience() {
        return DEFAULT_AUDIENCE;
    }

    public String getRedisKeyPrefix() {
        return RedisConstants.TOOL_AUTH_SESSION;
    }

    public boolean isProxyAuditEnabled() {
        return proxy.isAuditEnabled();
    }

    /**
     * 拼装下发 Agent 的绝对 Proxy 入口（写入 meta.proxy_url）。
     * 基址取 {@code local.domain}；未配置时返回 null。
     * 不依赖 {@link #enabled}，避免 skills meta 缓存与开关耦合。
     */
    public String buildAbsoluteProxyUrl(String toolCode) {
        if (toolCode == null || toolCode.isBlank()) {
            return null;
        }
        if (localDomain == null || localDomain.isBlank()) {
            return null;
        }
        String normalized = localDomain.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized + INVOKE_PATH_PREFIX + toolCode.trim();
    }

    @Data
    public static class Auth {
        /**
         * Apollo / 环境变量必配（生产）：JWT HMAC 密钥原文，任意非空串即可（运行时 SHA-512 派生）。
         * 勿写入仓库。
         */
        private String secret = "";
    }

    @Data
    public static class Proxy {
        /** Apollo 可覆盖：是否打印 Proxy 详细审计 INFO（失败 warn/error 不受此开关影响） */
        private boolean auditEnabled = true;
    }
}
