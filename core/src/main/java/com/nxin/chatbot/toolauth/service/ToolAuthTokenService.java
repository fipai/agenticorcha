package com.nxin.chatbot.toolauth.service;

import com.alibaba.fastjson2.JSON;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.toolauth.domain.ToolAuthSession;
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

@Slf4j
@Service
public class ToolAuthTokenService {

    @Resource
    private ToolGatewayProperties toolGatewayProperties;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    public String createToken(String userId, ToolAuthSession context) {
        if (StringUtils.isBlank(userId)) {
            throw new IllegalArgumentException("userId 不能为空");
        }
        SecretKey signingKey = getSigningKey();
        ToolAuthSession session = context == null ? new ToolAuthSession() : context;
        long now = System.currentTimeMillis();
        long expireAt = now + TimeUnit.MINUTES.toMillis(toolGatewayProperties.getExpireMinutes());
        String sid = UUID.randomUUID().toString();
        session.setSid(sid);
        session.setUserId(userId);
        session.setIssuedAt(now);
        session.setExpireAt(expireAt);

        long ttlSeconds = TimeUnit.MINUTES.toSeconds(toolGatewayProperties.getExpireMinutes());
        stringRedisTemplate.opsForValue().set(sessionKey(sid), JSON.toJSONString(session), ttlSeconds, TimeUnit.SECONDS);
        stringRedisTemplate.opsForValue().set(RedisConstants.TOOL_AUTH_IDX_USER + userId, sid, ttlSeconds, TimeUnit.SECONDS);
        if (session.getHumanId() != null) {
            stringRedisTemplate.opsForValue().set(
                    RedisConstants.TOOL_AUTH_IDX_USER_HUMAN + userId + ":" + session.getHumanId(),
                    sid, ttlSeconds, TimeUnit.SECONDS);
        }
        return Jwts.builder()
                .claim("sid", sid)
                .subject(userId)
                .audience().add(toolGatewayProperties.getAudience()).and()
                .issuer(toolGatewayProperties.getIssuer())
                .claim("typ", "tool")
                .claim("hid", session.getHumanId())
                .issuedAt(new Date(now))
                .expiration(new Date(expireAt))
                .signWith(signingKey)
                .compact();
    }

    public ToolAuthSession verifyToken(String compactJwt) {
        if (StringUtils.isBlank(compactJwt)) {
            return null;
        }
        try {
            Claims claims = Jwts.parser().verifyWith(getSigningKey()).build()
                    .parseSignedClaims(compactJwt).getPayload();
            java.util.Set<String> audience = claims.getAudience();
            if (!toolGatewayProperties.getIssuer().equals(claims.getIssuer())
                    || audience == null
                    || !audience.contains(toolGatewayProperties.getAudience())
                    || !"tool".equals(claims.get("typ", String.class))) {
                return null;
            }
            String sid = claims.get("sid", String.class);
            String value = stringRedisTemplate.opsForValue().get(sessionKey(sid));
            ToolAuthSession session = JSON.parseObject(value, ToolAuthSession.class);
            if (session == null || !claims.getSubject().equals(session.getUserId())
                    || session.getExpireAt() <= System.currentTimeMillis()) {
                return null;
            }
            return session;
        } catch (RuntimeException ex) {
            log.warn("[tool-auth] token verification failed: {}", ex.getMessage());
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
            throw new IllegalStateException("tool-auth secret 未配置");
        }
        // Apollo 可配任意非空串；SHA-512 派生固定长度密钥以满足 HS512
        try {
            byte[] keyBytes = java.security.MessageDigest.getInstance("SHA-512")
                    .digest(secret.getBytes(StandardCharsets.UTF_8));
            return Keys.hmacShaKeyFor(keyBytes);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("无法派生 tool-auth 签名密钥", e);
        }
    }

    private String sessionKey(String sid) {
        return toolGatewayProperties.getRedisKeyPrefix() + sid;
    }
}
