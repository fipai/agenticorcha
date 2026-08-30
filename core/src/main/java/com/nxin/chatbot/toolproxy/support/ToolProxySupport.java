package com.nxin.chatbot.toolproxy.support;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.toolauth.domain.ToolAuthSession;
import com.nxin.chatbot.toolproxy.domain.ToolRegistration;
import com.nxin.common.utils.LogPreviewUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tool Proxy 参数采集、分桶、身份校验/注入、默认值与 URL 拼装。
 */
@Component
public class ToolProxySupport {

    public static final String LOC_QUERY = "query";
    public static final String LOC_HEADER = "header";
    public static final String LOC_PATH = "path";
    public static final String LOC_FORM_DATA = "formData";
    public static final String LOC_BODY = "body";

    public static final Set<String> STRIP_KEYS = Set.of(
            "userId", "boId", "enterpriseId", "groupId", "humanId", "accountId",
            "datasetToken", "token", "X-Tool-Token", "x-tool-token");

    private static final Pattern PATH_PLACEHOLDER = Pattern.compile("\\{([^{}/]+)}|:([A-Za-z0-9_]+)");

    /**
     * 采集入站头时跳过。
     * <ul>
     *   <li>X-Tool-Token：仅供网关验票，不转下游；Authorization 可透传给下游业务鉴权。</li>
     *   <li>Accept-Encoding：客户端（如 Postman）常带 gzip；转发后下游返回压缩体，
     *       HttpClientService 按明文读会得到乱码并透传，故不向下游协商压缩。</li>
     * </ul>
     */
    private static final Set<String> SKIP_INBOUND_HEADERS = Set.of(
            "host", "content-length", "transfer-encoding", "connection", "expect",
            "accept-encoding", "x-tool-token", "cookie", "set-cookie");

    /** 审计日志中脱敏的 Header 名（小写） */
    private static final Set<String> AUDIT_REDACT_HEADER_KEYS = Set.of(
            "authorization", "cookie", "set-cookie", "x-tool-token", "proxy-authorization");

    /** Proxy 审计：请求/响应预览最大字符数 */
    public static final int AUDIT_PREVIEW_MAX_LEN = 2048;

    private static final ZoneId ZONE_ID = ZoneId.of("Asia/Shanghai");

    private final Clock relativeDefaultClock;

    public ToolProxySupport() {
        this(Clock.system(ZONE_ID));
    }

    ToolProxySupport(Clock relativeDefaultClock) {
        this.relativeDefaultClock = relativeDefaultClock;
    }

    // --- 参数分桶 ---

    public void putByLocation(Buckets buckets, String location, String name, Object value) {
        if (buckets == null || StringUtils.isBlank(name) || value == null) {
            return;
        }
        String text = String.valueOf(value);
        switch (normalize(location)) {
            case LOC_HEADER -> buckets.headers.put(name, text);
            case LOC_QUERY -> buckets.query.put(name, text);
            case LOC_PATH -> buckets.path.put(name, text);
            case LOC_FORM_DATA -> buckets.formData.put(name, text);
            default -> buckets.body.put(name, value);
        }
    }

    public String resolveLocation(JSONArray definitions, String paramName) {
        if (definitions == null || StringUtils.isBlank(paramName)) {
            return LOC_BODY;
        }
        for (int i = 0; i < definitions.size(); i++) {
            JSONObject def = definitions.getJSONObject(i);
            if (def == null) {
                continue;
            }
            if (paramName.equals(def.getString("name"))) {
                String location = def.getString("location");
                return StringUtils.isBlank(location) ? LOC_BODY : normalize(location);
            }
        }
        return LOC_BODY;
    }

    public boolean hasValueInBuckets(Buckets buckets, String name) {
        if (buckets == null || StringUtils.isBlank(name)) {
            return false;
        }
        return hasValue(buckets.headers.get(name))
                || hasValue(buckets.query.get(name))
                || hasValue(buckets.path.get(name))
                || hasValue(buckets.formData.get(name))
                || hasValue(buckets.body.get(name));
    }

    public JSONObject flatten(Buckets buckets) {
        JSONObject flat = new JSONObject();
        if (buckets == null) {
            return flat;
        }
        flat.putAll(buckets.headers);
        flat.putAll(buckets.query);
        flat.putAll(buckets.path);
        flat.putAll(buckets.formData);
        flat.putAll(buckets.body);
        return flat;
    }

    public String applyPath(String url, Map<String, String> pathParams) {
        if (StringUtils.isBlank(url) || pathParams == null || pathParams.isEmpty()) {
            return url;
        }
        String resolved = url;
        for (Map.Entry<String, String> entry : pathParams.entrySet()) {
            String encoded = URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8).replace("+", "%20");
            resolved = resolved
                    .replace("{" + entry.getKey() + "}", encoded)
                    .replace(":" + entry.getKey(), encoded);
        }
        return resolved;
    }

    public String appendQuery(String url, Map<String, String> query) {
        if (query == null || query.isEmpty()) {
            return url;
        }
        StringBuilder qs = new StringBuilder();
        for (Map.Entry<String, String> entry : query.entrySet()) {
            if (!qs.isEmpty()) {
                qs.append('&');
            }
            qs.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
        }
        return url + (url.contains("?") ? "&" : "?") + qs;
    }

    public String normalize(String location) {
        if (StringUtils.isBlank(location)) {
            return LOC_BODY;
        }
        String lower = location.trim().toLowerCase(Locale.ROOT);
        if ("formdata".equals(lower) || "form_data".equals(lower) || "form".equals(lower)) {
            return LOC_FORM_DATA;
        }
        return lower;
    }

    // --- HTTP 采集 ---

    public Buckets capture(HttpServletRequest request, String toolCode, String skillUrl) throws IOException {
        Buckets buckets = new Buckets();
        if (request == null) {
            return buckets;
        }
        captureQuery(request, buckets);
        captureHeaders(request, buckets);
        capturePathSuffix(request, toolCode, skillUrl, buckets);
        captureBodyOrForm(request, buckets);
        return buckets;
    }

    // --- in_parameters 定义 ---

    public ToolRegistration applyDefinitions(ToolRegistration registration, JSONArray parameterDefinitions) {
        Set<String> requiredContext = new LinkedHashSet<>(registration.getRequiredContext());
        List<ToolRegistration.IdentityInjectRule> injectRules = new ArrayList<>();
        for (int i = 0; i < parameterDefinitions.size(); i++) {
            JSONObject definition = parameterDefinitions.getJSONObject(i);
            if (definition == null) {
                continue;
            }
            String name = definition.getString("name");
            if (StringUtils.isBlank(name)) {
                continue;
            }
            if (definition.getBooleanValue("fromToken")) {
                String tokenField = definition.getString("tokenField");
                if (StringUtils.isNotBlank(tokenField)) {
                    // required 为空/缺省视为 true（与 meta enrich、强注入一致）
                    boolean required = resolveRequiredFlag(definition);
                    if (required) {
                        requiredContext.add(tokenField);
                    }
                    injectRules.add(new ToolRegistration.IdentityInjectRule(tokenField, name, required));
                }
            }
        }
        registration.setRequiredContext(requiredContext);
        registration.setIdentityInject(injectRules);
        registration.setParameterDefinitions(parameterDefinitions);
        return registration;
    }

    public void applyDefaults(Buckets buckets, JSONArray parameterDefinitions) {
        if (buckets == null || parameterDefinitions == null) {
            return;
        }
        for (int i = 0; i < parameterDefinitions.size(); i++) {
            JSONObject definition = parameterDefinitions.getJSONObject(i);
            if (definition == null) {
                continue;
            }
            String name = definition.getString("name");
            if (StringUtils.isBlank(name) || hasValueInBuckets(buckets, name)) {
                continue;
            }
            // 必填 fromToken 只信 Session，不补默认值；非必填 fromToken 可在 Token/入参皆空时补默认
            if (definition.getBooleanValue("fromToken") && resolveRequiredFlag(definition)) {
                continue;
            }
            String location = definition.getString("location");
            String defaultType = definition.getString("defaultType");
            if ("relative".equals(defaultType)) {
                String value = resolveRelativeDefault(
                        definition.getString("defaultExpr"), definition.getString("defaultFormat"));
                if (value != null) {
                    putByLocation(buckets, location, name, value);
                }
            } else if (definition.containsKey("default")) {
                // 默认值为 null/空串时不补，避免把未传参写成 "" 转发给下游
                Object defaultValue = definition.get("default");
                if (!hasValue(defaultValue)) {
                    continue;
                }
                putByLocation(buckets, location, name, defaultValue);
            }
        }
    }

    // --- 身份剥离 / 校验 / 注入 ---

    /**
     * 剥离客户端伪造的身份键。非必填 fromToken 的目标参数名予以保留，供 Token 缺失时回退。
     */
    public Buckets stripIdentity(Buckets buckets) {
        return stripIdentity(buckets, null);
    }

    public Buckets stripIdentity(Buckets buckets, ToolRegistration registration) {
        Buckets out = new Buckets();
        if (buckets == null) {
            return out;
        }
        Set<String> preserveKeys = optionalFromTokenTargetNames(registration);
        copyStripped(out.headers, buckets.headers, preserveKeys);
        copyStripped(out.query, buckets.query, preserveKeys);
        copyStripped(out.path, buckets.path, preserveKeys);
        copyStripped(out.formData, buckets.formData, preserveKeys);
        if (buckets.body != null) {
            buckets.body.forEach((key, value) -> {
                if (!isIdentityKey(key) || preserveKeys.contains(key)) {
                    out.body.put(key, value);
                }
            });
        }
        return out;
    }

    public Set<String> validateRequiredContext(ToolRegistration registration, ToolAuthSession session) {
        Set<String> missing = new LinkedHashSet<>();
        if (registration.getRequiredContext() == null) {
            return missing;
        }
        registration.getRequiredContext().forEach(field -> {
            if ("factoryId".equals(field)) {
                if (StringUtils.isBlank(session.getFactoryId())
                        || StringUtils.isBlank(session.getFactoryKey())) {
                    missing.add(field);
                }
                return;
            }
            if (StringUtils.isBlank(readSessionField(session, field))) {
                missing.add(field);
            }
        });
        return missing;
    }

    public Buckets injectFromSession(ToolRegistration registration, Buckets buckets, ToolAuthSession session) {
        Buckets safe = buckets == null ? new Buckets() : buckets;
        if (registration.getIdentityInject() == null || registration.getIdentityInject().isEmpty()) {
            putIfNotBlank(safe, LOC_BODY, "userId", session.getUserId());
            putIfNotBlank(safe, LOC_BODY, "enterpriseId", session.getEnterpriseId());
            putIfNotBlank(safe, LOC_BODY, "groupId", session.getGroupId());
            if (StringUtils.isNotBlank(session.getFactoryKey())
                    && StringUtils.isNotBlank(session.getFactoryId())) {
                putByLocation(safe, LOC_BODY, session.getFactoryKey(), session.getFactoryId());
            }
            return safe;
        }
        for (ToolRegistration.IdentityInjectRule rule : registration.getIdentityInject()) {
            String value = readSessionField(session, rule.sessionField());
            if (StringUtils.isBlank(value)) {
                continue;
            }
            // 必填+factoryId：键名跟 Session.factoryKey；非必填：用户配置的 name 是啥就是啥
            String targetName = rule.targetPath();
            if (rule.required() && "factoryId".equals(rule.sessionField())
                    && StringUtils.isNotBlank(session.getFactoryKey())) {
                targetName = session.getFactoryKey();
            }
            String location = resolveLocation(registration.getParameterDefinitions(), rule.targetPath());
            putByLocation(safe, location, targetName, value);
        }
        return safe;
    }

    // --- 相对默认值 ---

    public String resolveRelativeDefault(String expression, String format) {
        if (StringUtils.isBlank(expression) || StringUtils.isBlank(format)) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now(relativeDefaultClock)
                .atZone(relativeDefaultClock.getZone()).withZoneSameInstant(ZONE_ID).toLocalDateTime();
        LocalDateTime value = switch (expression) {
            case "today" -> now.toLocalDate().atStartOfDay();
            case "yesterday" -> now.toLocalDate().minusDays(1).atStartOfDay();
            case "now" -> now.withNano(0);
            case "this_month_start" -> now.withDayOfMonth(1).toLocalDate().atStartOfDay();
            case "this_month_end" -> monthEnd(now.toLocalDate());
            case "last_month_start" -> now.toLocalDate().minusMonths(1).withDayOfMonth(1).atStartOfDay();
            case "last_month_end" -> monthEnd(now.toLocalDate().minusMonths(1));
            case "last_7_days_start" -> now.toLocalDate().minusDays(6).atStartOfDay();
            default -> null;
        };
        return value == null ? null : value.format(DateTimeFormatter.ofPattern(format));
    }

    private LocalDateTime monthEnd(LocalDate date) {
        return date.withDayOfMonth(date.lengthOfMonth()).atTime(23, 59, 59);
    }

    private void captureQuery(HttpServletRequest request, Buckets buckets) {
        String qs = request.getQueryString();
        if (StringUtils.isBlank(qs)) {
            return;
        }
        for (String pair : qs.split("&")) {
            if (StringUtils.isBlank(pair)) {
                continue;
            }
            int eq = pair.indexOf('=');
            String rawKey = eq >= 0 ? pair.substring(0, eq) : pair;
            String rawVal = eq >= 0 ? pair.substring(eq + 1) : "";
            String key = urlDecode(rawKey);
            if (StringUtils.isNotBlank(key)) {
                buckets.query.put(key, urlDecode(rawVal));
            }
        }
    }

    private void captureHeaders(HttpServletRequest request, Buckets buckets) {
        Enumeration<String> names = request.getHeaderNames();
        if (names == null) {
            return;
        }
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (StringUtils.isBlank(name) || SKIP_INBOUND_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            String value = request.getHeader(name);
            if (value != null) {
                buckets.headers.put(name, value);
            }
        }
    }

    private void capturePathSuffix(HttpServletRequest request, String toolCode, String skillUrl, Buckets buckets) {
        String uri = request.getRequestURI();
        if (StringUtils.isBlank(uri) || StringUtils.isBlank(toolCode)) {
            return;
        }
        String marker = "/invoke/" + toolCode;
        int idx = uri.indexOf(marker);
        if (idx < 0) {
            return;
        }
        String suffix = uri.substring(idx + marker.length());
        if (suffix.startsWith("/")) {
            suffix = suffix.substring(1);
        }
        if (StringUtils.isBlank(suffix) || StringUtils.isBlank(skillUrl)) {
            return;
        }
        List<String> placeholders = new ArrayList<>();
        Matcher matcher = PATH_PLACEHOLDER.matcher(skillUrl);
        while (matcher.find()) {
            String name = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            if (StringUtils.isNotBlank(name)) {
                placeholders.add(name);
            }
        }
        if (placeholders.isEmpty()) {
            return;
        }
        String[] segments = suffix.split("/");
        for (int i = 0; i < placeholders.size() && i < segments.length; i++) {
            if (StringUtils.isNotBlank(segments[i])) {
                buckets.path.put(placeholders.get(i), urlDecode(segments[i]));
            }
        }
    }

    private void captureBodyOrForm(HttpServletRequest request, Buckets buckets) throws IOException {
        String contentType = request.getContentType();
        String ct = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        if (ct.contains("application/x-www-form-urlencoded")) {
            byte[] bytes = StreamUtils.copyToByteArray(request.getInputStream());
            if (bytes.length == 0) {
                return;
            }
            String raw = new String(bytes, resolveCharset(ct));
            for (String pair : raw.split("&")) {
                if (StringUtils.isBlank(pair)) {
                    continue;
                }
                int eq = pair.indexOf('=');
                String key = urlDecode(eq >= 0 ? pair.substring(0, eq) : pair);
                String val = urlDecode(eq >= 0 ? pair.substring(eq + 1) : "");
                if (StringUtils.isNotBlank(key)) {
                    buckets.formData.put(key, val);
                }
            }
            return;
        }
        if ("GET".equalsIgnoreCase(request.getMethod()) || "HEAD".equalsIgnoreCase(request.getMethod())) {
            return;
        }
        byte[] bytes = StreamUtils.copyToByteArray(request.getInputStream());
        if (bytes.length == 0) {
            return;
        }
        String raw = new String(bytes, resolveCharset(ct));
        if (StringUtils.isBlank(raw)) {
            return;
        }
        if (ct.contains("application/json") || raw.trim().startsWith("{") || raw.trim().startsWith("[")) {
            Object parsed = JSON.parse(raw);
            if (parsed instanceof JSONObject obj) {
                buckets.body.putAll(obj);
            } else {
                buckets.body.put("_raw", parsed);
            }
            return;
        }
        buckets.body.put("_rawText", raw);
    }

    private Charset resolveCharset(String contentType) {
        if (StringUtils.isBlank(contentType)) {
            return StandardCharsets.UTF_8;
        }
        for (String part : contentType.split(";")) {
            String p = part.trim();
            if (p.toLowerCase(Locale.ROOT).startsWith("charset=")) {
                try {
                    return Charset.forName(p.substring("charset=".length()).trim());
                } catch (RuntimeException ignored) {
                    return StandardCharsets.UTF_8;
                }
            }
        }
        return StandardCharsets.UTF_8;
    }

    private String urlDecode(String raw) {
        if (raw == null) {
            return "";
        }
        return URLDecoder.decode(raw, StandardCharsets.UTF_8);
    }

    private void putIfNotBlank(Buckets buckets, String location, String key, String value) {
        if (StringUtils.isNotBlank(value)) {
            putByLocation(buckets, location, key, value);
        }
    }

    private void copyStripped(Map<String, String> target, Map<String, String> source, Set<String> preserveKeys) {
        if (source == null) {
            return;
        }
        source.forEach((key, value) -> {
            if (!isIdentityKey(key) || (preserveKeys != null && preserveKeys.contains(key))) {
                target.put(key, value);
            }
        });
    }

    /** 非必填 fromToken 的下游参数名：剥离时保留，便于 Token 空时用客户端非空值。 */
    private Set<String> optionalFromTokenTargetNames(ToolRegistration registration) {
        if (registration == null || registration.getIdentityInject() == null
                || registration.getIdentityInject().isEmpty()) {
            return Set.of();
        }
        Set<String> names = new LinkedHashSet<>();
        for (ToolRegistration.IdentityInjectRule rule : registration.getIdentityInject()) {
            if (!rule.required() && StringUtils.isNotBlank(rule.targetPath())) {
                names.add(rule.targetPath());
            }
        }
        return names;
    }

    private boolean isIdentityKey(String key) {
        if (STRIP_KEYS.contains(key)) {
            return true;
        }
        String normalized = key.toLowerCase(Locale.ROOT);
        return normalized.startsWith("factory") || normalized.endsWith("farmid");
    }

    private String readSessionField(ToolAuthSession session, String field) {
        if (session == null || field == null) {
            return null;
        }
        return switch (field) {
            case "userId" -> session.getUserId();
            case "enterpriseId" -> session.getEnterpriseId();
            case "groupId" -> session.getGroupId();
            case "factoryId" -> session.getFactoryId();
            case "factoryKey" -> session.getFactoryKey();
            case "humanId" -> session.getHumanId() == null ? null : String.valueOf(session.getHumanId());
            case "humanCode" -> session.getHumanCode();
            case "accountId" -> session.getAccountId();
            case "systems" -> session.getSystems() == null ? null : String.valueOf(session.getSystems());
            default -> null;
        };
    }

    private boolean hasValue(Object value) {
        return value != null && (!(value instanceof String text) || StringUtils.isNotBlank(text));
    }

    /**
     * in_parameters.required：缺省或 null 视为 true（fromToken 空 required 即强注入）。
     */
    private boolean resolveRequiredFlag(JSONObject definition) {
        if (definition == null || !definition.containsKey("required") || definition.get("required") == null) {
            return true;
        }
        Object v = definition.get("required");
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof Number n) {
            return n.intValue() != 0;
        }
        if (v instanceof String s) {
            String text = s.trim();
            return !("0".equals(text) || "false".equalsIgnoreCase(text));
        }
        return definition.getBooleanValue("required");
    }

    /**
     * 审计日志用：参数桶摘要（Header 敏感值脱敏，整体截断）。
     *
     * @param buckets 代发前的安全桶，可为 null
     * @return 可直接打日志的预览串
     */
    public String formatBucketsForAudit(Buckets buckets) {
        if (buckets == null) {
            return "null";
        }
        JSONObject summary = new JSONObject(new LinkedHashMap<>());
        summary.put("query", buckets.query);
        summary.put("path", buckets.path);
        summary.put("form", buckets.formData);
        summary.put("body", buckets.body);
        summary.put("headers", redactHeadersForAudit(buckets.headers));
        return LogPreviewUtils.truncateForLog(summary.toJSONString(), AUDIT_PREVIEW_MAX_LEN);
    }

    /**
     * 审计日志用：下游响应体预览（JSON 按字段截断字符串值）。
     *
     * @param response 下游原始响应，可为 null
     * @return 可直接打日志的预览串
     */
    public String formatResponseForAudit(String response) {
        if (response == null) {
            return "null";
        }
        String trimmed = response.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return LogPreviewUtils.truncateJsonStringValuesForLog(response, AUDIT_PREVIEW_MAX_LEN);
        }
        return LogPreviewUtils.truncateForLog(response, AUDIT_PREVIEW_MAX_LEN);
    }

    private Map<String, String> redactHeadersForAudit(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return Map.of();
        }
        Map<String, String> redacted = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            String key = entry.getKey();
            if (key != null && AUDIT_REDACT_HEADER_KEYS.contains(key.toLowerCase(Locale.ROOT))) {
                redacted.put(key, "***");
            } else {
                redacted.put(key, entry.getValue());
            }
        }
        return redacted;
    }

    public static final class Buckets {
        public final Map<String, String> headers = new LinkedHashMap<>();
        public final Map<String, String> query = new LinkedHashMap<>();
        public final Map<String, String> path = new LinkedHashMap<>();
        public final Map<String, String> formData = new LinkedHashMap<>();
        public final JSONObject body = new JSONObject();
    }
}
