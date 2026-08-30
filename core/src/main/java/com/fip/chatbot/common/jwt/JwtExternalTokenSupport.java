package com.nxin.chatbot.common.jwt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nxin.common.exception.ServiceException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.SignatureException;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * 外部 JWT 最简校验：用公钥验签；时间仅依赖标准 {@code exp}（与 {@link JwtExternalVerifyOptions#getClockSkewSeconds()} 容差），算法仅允许 RS256 / EdDSA-Ed25519。
 */
public final class JwtExternalTokenSupport {

    private static final ObjectMapper JWT_HEADER_OBJECT_MAPPER = new ObjectMapper();

    private JwtExternalTokenSupport() {}

    /**
     * 校验签名与 {@code exp}，返回解析后的 Claims（业务字段自行读取）。
     */
    public static Claims verify(String compactJwt, JwtExternalVerifyOptions options) throws ServiceException {
        if (compactJwt == null || compactJwt.isBlank()) {
            throw new ServiceException("JWT 为空");
        }
        if (options == null) {
            throw new ServiceException("校验选项为空");
        }

        String pemBody = resolvePemBody(options);
        String trimmedJwt = compactJwt.trim();

        try {
            String alg = parseAlgFromUnsignedHeader(trimmedJwt);
            assertAllowedAlgorithm(alg);
            PublicKey publicKey = parsePublicKeyPem(pemBody, alg);

            return Jwts.parser()
                    .verifyWith(publicKey)
                    .clockSkewSeconds(options.getClockSkewSeconds())
                    .build()
                    .parseSignedClaims(trimmedJwt)
                    .getPayload();
        } catch (ServiceException e) {
            throw e;
        } catch (ExpiredJwtException e) {
            throw new ServiceException("JWT 已过期", e);
        } catch (SignatureException e) {
            throw new ServiceException("JWT 签名无效", e);
        } catch (MalformedJwtException e) {
            throw new ServiceException("JWT 解析失败", e);
        } catch (JwtException e) {
            if (e.getCause() instanceof java.security.SignatureException) {
                throw new ServiceException("JWT 签名无效", e);
            }
            throw new ServiceException("JWT 校验失败", e);
        } catch (Exception e) {
            throw new ServiceException("JWT 校验失败", e);
        }
    }

    private static String parseAlgFromUnsignedHeader(String jwt) throws ServiceException {
        String[] parts = jwt.split("\\.");
        if (parts.length != 3) {
            throw new ServiceException("JWT 格式无效");
        }
        try {
            byte[] json = Decoders.BASE64URL.decode(parts[0]);
            JsonNode root = JWT_HEADER_OBJECT_MAPPER.readTree(json);
            JsonNode algNode = root.get("alg");
            if (algNode == null || !algNode.isTextual()) {
                throw new ServiceException("JWT Header 缺少 alg");
            }
            return algNode.asText();
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("JWT Header 解析失败", e);
        }
    }

    private static void assertAllowedAlgorithm(String alg) throws ServiceException {
        if (!"RS256".equals(alg) && !"EdDSA".equals(alg)) {
            throw new ServiceException("不支持的 JWT 签名算法");
        }
    }

    private static PublicKey parsePublicKeyPem(String pemBody, String alg) throws ServiceException {
        try {
            byte[] der = pemToDer(pemBody);
            if ("RS256".equals(alg)) {
                return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
            }
            if ("EdDSA".equals(alg)) {
                return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der));
            }
            throw new ServiceException("不支持的 JWT 签名算法");
        } catch (ServiceException e) {
            throw e;
        } catch (InvalidKeySpecException | NoSuchAlgorithmException e) {
            throw new ServiceException("JWT 公钥解析失败", e);
        }
    }

    private static byte[] pemToDer(String pem) throws ServiceException {
        String normalized = pem
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s+", "");
        try {
            return Base64.getDecoder().decode(normalized);
        } catch (IllegalArgumentException e) {
            throw new ServiceException("JWT 公钥 PEM 解析失败", e);
        }
    }

    private static String resolvePemBody(JwtExternalVerifyOptions options) throws ServiceException {
        String raw = options.getPublicKeyPemOrWrapped();
        if (raw == null || raw.isBlank()) {
            throw new ServiceException("JWT 公钥未配置");
        }
        String trimmed = raw.trim();
        if (options.isPemBase64Wrapped()) {
            try {
                String normalized = trimmed.replaceAll("\\s+", "");
                byte[] decoded = Base64.getDecoder().decode(normalized);
                return new String(decoded, StandardCharsets.UTF_8).trim();
            } catch (IllegalArgumentException e) {
                throw new ServiceException("JWT 公钥 Base64 解码失败", e);
            }
        }
        return trimmed;
    }
}
