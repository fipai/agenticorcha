package com.nxin.chatbot.common.jwt;

import lombok.Getter;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/**
 * 外部 JWT 最简校验选项：公钥 PEM + 可选 Base64 包裹 + 时钟偏差（用于 exp）。
 */
@Getter
public final class JwtExternalVerifyOptions implements Serializable {

    @Serial
    private static final long serialVersionUID = -3982851439849288409L;

    /** PEM 编码的公钥（RSA 或 Ed25519），或 Base64(UTF-8 PEM 全文) 包裹后的内容。 */
    private final String publicKeyPemOrWrapped;
    /** 为 true 时先将 {@link #publicKeyPemOrWrapped} 按 Base64 解码为 UTF-8 字符串再当作 PEM 解析。 */
    private final boolean pemBase64Wrapped;
    /** 时钟偏差（秒），用于校验 exp，非负。 */
    private final long clockSkewSeconds;

    public JwtExternalVerifyOptions(String publicKeyPemOrWrapped, boolean pemBase64Wrapped, long clockSkewSeconds) {
        if (clockSkewSeconds < 0) {
            throw new IllegalArgumentException("clockSkewSeconds must be non-negative");
        }
        this.publicKeyPemOrWrapped = publicKeyPemOrWrapped;
        this.pemBase64Wrapped = pemBase64Wrapped;
        this.clockSkewSeconds = clockSkewSeconds;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        JwtExternalVerifyOptions that = (JwtExternalVerifyOptions) o;
        return pemBase64Wrapped == that.pemBase64Wrapped
                && clockSkewSeconds == that.clockSkewSeconds
                && Objects.equals(publicKeyPemOrWrapped, that.publicKeyPemOrWrapped);
    }

    @Override
    public int hashCode() {
        return Objects.hash(publicKeyPemOrWrapped, pemBase64Wrapped, clockSkewSeconds);
    }
}
