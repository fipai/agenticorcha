package com.nxin.chatbot.common.client;

import org.apache.commons.lang3.StringUtils;

/**
 * 开放平台「架构 PDPI」令牌接口返回的 {@code data} 结构，供业务侧复用。
 *
 * @param tokenType 通常为 {@code Bearer}
 * @param expiresIn 有效期（秒）
 * @param token       访问令牌（勿写入日志）
 */
public record ArchitecturePdpiToken(String tokenType, long expiresIn, String token) {

    /**
     * 拼成可直接写入 {@code Authorization} 请求头的值，例如 {@code Bearer eyJ...}。
     *
     * @return 非空则返回「类型 + 空格 + token」；参数不足时返回 null
     */
    public String authorizationValue() {
        if (StringUtils.isBlank(token)) {
            return null;
        }
        String type = StringUtils.isBlank(tokenType) ? "Bearer" : tokenType.trim();
        return type + " " + token.trim();
    }
}
