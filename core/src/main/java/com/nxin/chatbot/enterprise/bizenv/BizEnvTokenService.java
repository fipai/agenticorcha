package com.nxin.chatbot.enterprise.bizenv;

import com.alibaba.fastjson2.JSON;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.toolproxy.config.ToolGatewayProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 业务环境参数 Token：模式对齐 tool-auth，typ={@value #TOKEN_TYP}。
 * <p>签名密钥复用 {@code chatbot.tool.auth.secret}，Redis 独立前缀。
 */
@Slf4j
@Service
public class BizEnvTokenService {

    public static final String TOKEN_TYP = "bizenv";
    public static final String ISSUER = "chatbot-biz-env";
    public static final String AUDIENCE = "enterprise-gateway";
    public static final String HEADER_BIZ_ENV_TOKEN = "X-Biz-Env-Token";

    @Resource
    private ToolGatewayProperties toolGatewayProperties;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    public String createToken(String userId, BizEnvSession context) {
        if (StringUtils.isBlank(userId)) {
            throw new IllegalArgumentException("userId 不能为空");
        }
        if (context == null || StringUtils.isBlank(context.getEnterpriseId())
            || StringUtils.isBlank(context.getGroupId())) {
            throw new IllegalArgumentException("enterpriseId、groupId 不能为空");
        }
        SecretKey signingKey = getSigningKey();
        long now = System.currentTimeMillis();
        long expireAt = now + TimeUnit.MINUTES.toMillis(toolGatewayProperties.getExpireMinutes());
        String sid = UUID.randomUUID().toString();
        context.setSid(sid);
        context.setUserId(userId);
        context.setIssuedAt(now);
        context.setExpireAt(expireAt);

        long ttlSeconds = TimeUnit.MINUTES.toSeconds(toolGatewayProperties.getExpireMinutes());
        stringRedisTemplate.opsForValue().set(sessionKey(sid), JSON.toJSONString(context), ttlSeconds, TimeUnit.SECONDS);
        stringRedisTemplate.opsForValue().set(RedisConstants.BIZ_ENV_IDX_USER + userId, sid, ttlSeconds, TimeUnit.SECONDS);

        return Jwts.builder()
            .claim("sid", sid)
            .subject(userId)
            .audience().add(AUDIENCE).and()
            .issuer(ISSUER)
            .claim("typ", TOKEN_TYP)
            .claim("eid", context.getEnterpriseId())
            .claim("gid", context.getGroupId())
            .issuedAt(new Date(now))
            .expiration(new Date(expireAt))
            .signWith(signingKey)
            .compact();
    }

    public BizEnvSession verifyToken(String compactJwt) {
        if (StringUtils.isBlank(compactJwt)) {
            return null;
        }
        try {
            Claims claims = Jwts.parser().verifyWith(getSigningKey()).build()
                .parseSignedClaims(compactJwt).getPayload();
            java.util.Set<String> audience = claims.getAudience();
            if (!ISSUER.equals(claims.getIssuer())
                || audience == null
                || !audience.contains(AUDIENCE)
                || !TOKEN_TYP.equals(claims.get("typ", String.class))) {
                return null;
            }
            String sid = claims.get("sid", String.class);
            String value = stringRedisTemplate.opsForValue().get(sessionKey(sid));
            BizEnvSession session = JSON.parseObject(value, BizEnvSession.class);
            if (session == null || !claims.getSubject().equals(session.getUserId())
                || session.getExpireAt() <= System.currentTimeMillis()) {
                return null;
            }
            return session;
        } catch (RuntimeException ex) {
            log.warn("[biz-env] token verification failed: {}", ex.getMessage());
            return null;
        }
    }

    public void revoke(String sid) {
        if (!StringUtils.isBlank(sid)) {
            stringRedisTemplate.delete(sessionKey(sid));
        }
    }

    private SecretKey getSigningKey() {
        String secret = toolGatewayProperties.getAuthSecret();
        if (StringUtils.isBlank(secret)) {
            throw new IllegalStateException("biz-env/tool-auth secret 未配置（chatbot.tool.auth.secret）");
        }
        try {
            byte[] keyBytes = java.security.MessageDigest.getInstance("SHA-512")
                .digest(secret.getBytes(StandardCharsets.UTF_8));
            return Keys.hmacShaKeyFor(keyBytes);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("无法派生 biz-env 签名密钥", e);
        }
    }

    private String sessionKey(String sid) {
        return RedisConstants.BIZ_ENV_SESSION + sid;
    }
}
