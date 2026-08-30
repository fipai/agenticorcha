package com.nxin.chatbot.toolproxy.adapter;

import com.alibaba.fastjson2.JSON;
import com.nxin.chatbot.common.utils.EnvironmentUtil;
import com.nxin.chatbot.digital.dao.SkillDetailDao;
import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.toolproxy.config.ToolGatewayProperties;
import com.nxin.chatbot.toolproxy.domain.ToolRegistration;
import com.nxin.chatbot.toolproxy.support.ToolProxySupport;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import com.nxin.common.utils.HttpJsonResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 按 skill_detail 对下游做 HTTP 代发。
 */
@Slf4j
@Component
public class ToolProxyExecutor {

    @Resource
    private SkillDetailDao skillDetailDao;
    @Resource
    private ToolProxySupport toolProxySupport;
    @Resource
    private Environment environment;
    @Resource
    private ToolGatewayProperties toolGatewayProperties;

    /**
     * 代发下游。
     *
     * @return 网关自身失败（技能缺失、传输失败等）为 {@link SysResult}；
     *         已收到下游 HTTP 响应（含 204/4xx/5xx）则原样返回下游 body（不包 SysResult）
     */
    public Object invoke(ToolRegistration registration, ToolProxySupport.Buckets buckets, String httpMethod) {
        long startMs = System.currentTimeMillis();
        SkillDetail skill = skillDetailDao.selectByCode(registration.getSkillCode());
        if (skill == null || !Boolean.TRUE.equals(skill.getStatus())) {
            log.warn("[tool-proxy] http forward skill missing, toolCode={}, skillCode={}",
                    registration.getToolCode(), registration.getSkillCode());
            return SysResult.fail(ToolRegistration.ERR_TOOL_NOT_FOUND, "技能不存在或已禁用");
        }
        String url = resolveUrl(skill);
        if (StringUtils.isBlank(url)) {
            log.warn("[tool-proxy] http forward url blank, toolCode={}, skillId={}",
                    registration.getToolCode(), skill.getId());
            return SysResult.fail(ToolRegistration.ERR_DOWNSTREAM_FAIL, "技能下游地址为空");
        }
        ToolProxySupport.Buckets safeBuckets = buckets == null ? new ToolProxySupport.Buckets() : buckets;
        String method = StringUtils.isBlank(httpMethod) ? "POST" : httpMethod.trim().toUpperCase(Locale.ROOT);
        boolean asForm = shouldPostAsForm(skill, safeBuckets);
        audit("[tool-proxy] http forward start, toolCode={}, skillId={}, method={}, asForm={}, contentType={}, url={}",
                registration.getToolCode(), skill.getId(), method, asForm, skill.getContentType(), url);
        try {
            // 1）代发下游（透传任意 HTTP 状态）
            HttpJsonResult httpResult = execute(skill, url, safeBuckets, httpMethod);
            long costMs = System.currentTimeMillis() - startMs;
            // 2）仅传输失败（无 HTTP 响应）视为网关失败
            if (!httpResult.hasHttpResponse()) {
                log.warn("[tool-proxy] http forward transport fail, toolCode={}, method={}, url={}, costMs={}, error={}",
                        registration.getToolCode(), method, url, costMs, httpResult.errorMessage());
                return SysResult.fail(ToolRegistration.ERR_DOWNSTREAM_FAIL, "下游调用失败");
            }
            String result = httpResult.bodyOrEmpty();
            audit("[tool-proxy] http forward ok, toolCode={}, method={}, httpStatus={}, respLen={}, costMs={}, response={}",
                    registration.getToolCode(), method, httpResult.statusCode(), result.length(), costMs,
                    toolProxySupport.formatResponseForAudit(result));
            // 3）透传下游 body（含 204 空体、4xx/5xx 业务错误体），不包 SysResult
            return parseDownstreamBody(result);
        } catch (RuntimeException ex) {
            log.error("[tool-proxy] skill forwarding failed, toolCode={}, method={}, url={}, costMs={}",
                    registration.getToolCode(), method, url, System.currentTimeMillis() - startMs, ex);
            return SysResult.fail(ToolRegistration.ERR_DOWNSTREAM_FAIL, "下游调用失败");
        }
    }

    /**
     * 下游响应解析为 JSON 对象/数组；非 JSON 文本原样返回。
     */
    private static Object parseDownstreamBody(String result) {
        try {
            return JSON.parse(result);
        } catch (RuntimeException ex) {
            return result;
        }
    }

    private void audit(String pattern, Object... args) {
        if (toolGatewayProperties != null && toolGatewayProperties.isProxyAuditEnabled()) {
            log.info(pattern, args);
        }
    }

    private HttpJsonResult execute(SkillDetail skill, String url, ToolProxySupport.Buckets buckets, String httpMethod) {
        String resolvedUrl = toolProxySupport.applyPath(url, buckets.path);
        resolvedUrl = toolProxySupport.appendQuery(resolvedUrl, buckets.query);
        Map<String, String> headers = new LinkedHashMap<>(buckets.headers);
        // 1）去掉客户端压缩协商，避免下游返回 gzip 明文误读成乱码
        stripAcceptEncoding(headers);
        String method = StringUtils.isBlank(httpMethod) ? "POST" : httpMethod.trim().toUpperCase(Locale.ROOT);

        if ("GET".equals(method) || "HEAD".equals(method)) {
            return HttpClientService.doGetPassThrough(resolvedUrl, headers);
        }
        boolean asForm = shouldPostAsForm(skill, buckets);
        if ("DELETE".equals(method)) {
            String body = asForm ? null : buckets.body.toJSONString();
            return HttpClientService.doDeletePassThrough(resolvedUrl, headers, body);
        }
        if (asForm) {
            Map<String, String> form = new LinkedHashMap<>(buckets.formData);
            buckets.body.forEach((key, value) -> form.putIfAbsent(key, String.valueOf(value)));
            if ("PUT".equals(method)) {
                return HttpClientService.doPutFormPassThrough(resolvedUrl, headers, form, StandardCharsets.UTF_8);
            }
            if ("PATCH".equals(method)) {
                return HttpClientService.doPatchFormPassThrough(resolvedUrl, headers, form, StandardCharsets.UTF_8);
            }
            return HttpClientService.doPostFormPassThrough(resolvedUrl, headers, form, StandardCharsets.UTF_8);
        }
        String json = buckets.body.toJSONString();
        if ("PUT".equals(method)) {
            return HttpClientService.doPutJsonPassThrough(resolvedUrl, headers, json);
        }
        if ("PATCH".equals(method)) {
            return HttpClientService.doPatchJsonPassThrough(resolvedUrl, headers, json);
        }
        return HttpClientService.doPostJsonPassThrough(resolvedUrl, headers, json);
    }

    private boolean shouldPostAsForm(SkillDetail skill, ToolProxySupport.Buckets buckets) {
        if (buckets.formData != null && !buckets.formData.isEmpty()) {
            return true;
        }
        return Integer.valueOf(2).equals(skill.getContentType());
    }

    /** 不向下游转发 Accept-Encoding，由调用方自行决定是否压缩（当前 HttpClient 按明文读 body）。 */
    private static void stripAcceptEncoding(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return;
        }
        headers.entrySet().removeIf(entry -> entry.getKey() != null
                && "accept-encoding".equalsIgnoreCase(entry.getKey()));
    }

    private String resolveUrl(SkillDetail skill) {
        if (!isProductionProfile() && StringUtils.isNotBlank(skill.getUrlTest())) {
            return skill.getUrlTest();
        }
        return skill.getUrl();
    }

    private boolean isProductionProfile() {
        String[] profiles = environment.getActiveProfiles();
        if (profiles != null) {
            for (String profile : profiles) {
                if ("pro".equalsIgnoreCase(profile) || "prod".equalsIgnoreCase(profile)
                        || "production".equalsIgnoreCase(profile)) {
                    return true;
                }
            }
        }
        String legacy = EnvironmentUtil.thisSystemParam;
        return "pro".equalsIgnoreCase(legacy) || "prod".equalsIgnoreCase(legacy);
    }
}
