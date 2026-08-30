package com.nxin.chatbot.common.jwt;

import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 不验签，仅 Base64URL 解码 JWT 第二段 payload 并解析为 JSON。
 * <p>适用于读取 {@code iat}/{@code exp}/业务自定义声明等；<strong>不可</strong>作为鉴权唯一依据，
 * 需要可信身份时请使用 {@link JwtExternalTokenVerifier}。</p>
 */
@Slf4j
public final class JwtUnsignedPayloadParser {

    private JwtUnsignedPayloadParser() {
    }

    /**
     * 解析 JWT payload 为只读快照（支持入参带或不带 {@code Bearer } 前缀）。
     *
     * @param jwtOrBearer 紧凑 JWT 或 {@code Authorization} 风格完整值
     * @return 成功时非 null；格式非法、解码失败或 JSON 为空时 null
     */
    public static JwtPayloadSnapshot parseBasicInfo(String jwtOrBearer) {
        String raw = stripBearerPrefix(jwtOrBearer);
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        String[] parts = raw.split("\\.");
        if (parts.length < 2) {
            log.warn("[jwt-parse] JWT 分段不足");
            return null;
        }
        try {
            byte[] jsonBytes = Base64.getUrlDecoder().decode(parts[1]);
            JSONObject jo = JSONObject.parseObject(new String(jsonBytes, StandardCharsets.UTF_8));
            if (jo == null || jo.isEmpty()) {
                return null;
            }
            Map<String, Object> map = new LinkedHashMap<>(jo.size());
            for (String key : jo.keySet()) {
                map.put(key, jo.get(key));
            }
            JwtPayloadSnapshot jwtPayloadSnapshot = new JwtPayloadSnapshot(Collections.unmodifiableMap(map));
            log.info("[jwt-parse] 解析成功，claims: {}", jwtPayloadSnapshot.getClaims());
            return jwtPayloadSnapshot;
        } catch (IllegalArgumentException e) {
            log.warn("[jwt-parse] payload Base64URL 解码失败");
            return null;
        }
    }

    /**
     * 从 {@link #parseBasicInfo(String)} 的结果中读取指定字段。
     *
     * @param snapshot  非 null
     * @param fieldName payload 内键名，如 {@code user_id}、{@code group_id}
     * @return 对应 Java 类型（数字可能为 {@link Long}/{@link Integer} 等）；无键或参数非法时 null
     */
    public static Object getClaimValue(JwtPayloadSnapshot snapshot, String fieldName) {
        if (snapshot == null) {
            return null;
        }
        return snapshot.getClaim(fieldName);
    }

    private static String stripBearerPrefix(String value) {
        if (value == null) {
            return null;
        }
        String s = value.trim();
        if (s.regionMatches(true, 0, "Bearer", 0, 6)) {
            int i = 6;
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
            return i < s.length() ? s.substring(i).trim() : "";
        }
        return s;
    }
}
