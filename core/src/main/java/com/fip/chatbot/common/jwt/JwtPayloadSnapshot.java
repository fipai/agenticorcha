package com.nxin.chatbot.common.jwt;

import lombok.Getter;

import java.util.Map;

/**
 * JWT payload 解码后的只读快照（不经过验签）。
 * <p>由 {@link JwtUnsignedPayloadParser#parseBasicInfo(String)} 构造。</p>
 */
@Getter
public final class JwtPayloadSnapshot {

    /**
     * -- GETTER --
     *  全部标准与自定义声明，键顺序与 payload JSON 中一致。
     */
    private final Map<String, Object> claims;

    JwtPayloadSnapshot(Map<String, Object> claims) {
        this.claims = claims;
    }

    /**
     * 与 {@link JwtUnsignedPayloadParser#getClaimValue(JwtPayloadSnapshot, String)} 等价，实例侧便捷读取。
     */
    public Object getClaim(String fieldName) {
        if (fieldName == null || fieldName.isBlank()) {
            return null;
        }
        return claims.get(fieldName);
    }
}
