package com.nxin.chatbot.common.jwt;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 外部 JWT 校验相关配置（算法仅来自 Token Header，此处不包含算法项）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "jwt.external")
public class JwtExternalProperties {

    /**
     * PEM 公钥全文，或由 {@link #publicKeyPemBase64Wrapped} 指明为 Base64(UTF-8 PEM) 包裹。
     * 若同时配置了 {@link #publicKeyPemPath} 且非空，则优先从文件读取，本字段可留空。
     */
    private String publicKeyPem = "";

    /**
     * PEM 公钥来源路径，非空时优先于 {@link #publicKeyPem}。
     * <ul>
     *   <li>{@code classpath:jwt/development/public.pem}、{@code classpath:jwt/production/public.pem}：与 {@code src/main/resources/jwt/} 下按环境分子目录的约定一致（由 {@code application.yml} 默认拼接）</li>
     *   <li>其它 {@code classpath:} 前缀：任意 classpath 资源</li>
     *   <li>无前缀：本地文件路径，由 {@link java.nio.file.Files#readString} 读取</li>
     * </ul>
     */
    private String publicKeyPemPath = "";

    /** 为 true 时先将 {@link #publicKeyPem} 按 Base64 解码为 UTF-8 再解析 PEM。 */
    private boolean publicKeyPemBase64Wrapped = false;

    /** 校验 exp 时允许的时钟偏差（秒），默认 60。 */
    private long clockSkewSeconds = 60L;
}
