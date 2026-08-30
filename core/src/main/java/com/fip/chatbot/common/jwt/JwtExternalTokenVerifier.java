package com.nxin.chatbot.common.jwt;

import com.nxin.common.exception.ServiceException;
import io.jsonwebtoken.Claims;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Spring 门面：从配置读取公钥，调用 {@link JwtExternalTokenSupport}（仅验签 + exp）。
 */
@Component
@RequiredArgsConstructor
public class JwtExternalTokenVerifier {

    private static final String CLASSPATH_PREFIX = "classpath:";

    private final JwtExternalProperties properties;
    private final ResourceLoader resourceLoader;

    /** Bean 初始化完成后解析公钥与选项并缓存，避免每次验签重复读文件 / Classpath。 */
    private JwtExternalVerifyOptions cachedVerifyOptions;

    @PostConstruct
    void loadVerifyOptionsAtStartup() {
        try {
            cachedVerifyOptions = new JwtExternalVerifyOptions(
                    resolvePublicKeyPemOrWrapped(),
                    properties.isPublicKeyPemBase64Wrapped(),
                    properties.getClockSkewSeconds());
        } catch (ServiceException e) {
            throw new IllegalStateException("加载外部 JWT 校验公钥失败", e);
        }
    }

    /** 校验原始 JWT（不含 Bearer），返回 {@link Claims}。 */
    public Claims verifyRawJwt(String compactJwt) throws ServiceException {
        return JwtExternalTokenSupport.verify(compactJwt, cachedVerifyOptions);
    }

    /** 校验 {@code Authorization: Bearer &lt;token&gt;}。 */
    public Claims verifyAuthorizationHeader(String authorizationHeader) throws ServiceException {
        if (!StringUtils.hasText(authorizationHeader)) {
            throw new ServiceException("Authorization 头为空");
        }
        String v = authorizationHeader.trim();
        if (!v.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new ServiceException("Authorization 须为 Bearer 格式");
        }
        String token = v.substring(7).trim();
        if (!StringUtils.hasText(token)) {
            throw new ServiceException("Bearer Token 为空");
        }
        return verifyRawJwt(token);
    }

    private String resolvePublicKeyPemOrWrapped() throws ServiceException {
        if (!StringUtils.hasText(properties.getPublicKeyPemPath())) {
            return properties.getPublicKeyPem() != null ? properties.getPublicKeyPem() : "";
        }
        String raw = properties.getPublicKeyPemPath().trim();
        if (raw.regionMatches(true, 0, CLASSPATH_PREFIX, 0, CLASSPATH_PREFIX.length())) {
            Resource resource = resourceLoader.getResource(raw);
            if (!resource.exists()) {
                throw new ServiceException("JWT 公钥 classpath 资源不存在: " + raw);
            }
            try (InputStream in = resource.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
            } catch (IOException e) {
                throw new ServiceException("JWT 公钥 classpath 资源读取失败: " + raw, e);
            }
        }
        Path path = Path.of(raw);
        try {
            return Files.readString(path, StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            throw new ServiceException("JWT 公钥文件读取失败: " + path, e);
        }
    }
}
