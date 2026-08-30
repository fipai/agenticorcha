package com.nxin.chatbot.mall.client;

import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 商城 newx 会员认证接口客户端。
 * 调用 selMemberByLogin，请求头由调用方传入（X-App-Code、X-App-Timestamp、X-App-Sign、X-App-Ticket-{appCode}），
 * 并增加 {@code X-System-Host} 供下游识别来源；与 Apollo 中多 baseUrl、允许 host 配置配合使用。
 *
 * <p>配置：仅 {@code newx.member.api.baseUrl}，支持英文逗号分隔的多个根地址，如
 * {@code https://apinewx.t.nxin.com,https://apinewx.nxin.com}，顺序中第一个为未传 {@code X-System-Host} 时的默认。</p>
 * <p>已传 {@code X-System-Host} 时，其值须与各根地址解析出的 host 严格对应（白名单外即非法）。</p>
 *
 * @author agenticorcha-console-service
 * @see com.nxin.chatbot.mall.filter.MallAuthFilter
 */
@Slf4j
@Component
public class NewxMemberApiClient {

    public static final String HEADER_X_SYSTEM_HOST = "x-system-host";
    private static final String CONFIG_BASE_URL = "newx.member.api.baseUrl";
    private static final int DEFAULT_TIMEOUT_SECONDS = 10;
    private static final String PATH = "/openapi/newx/member/memberLogin/expose/one/selMemberByLogin";

    /**
     * 从请求中拷贝 X-App-* 请求头到调用 newx 接口的 header Map（不含 X-System-Host，由
     * {@link #selMemberByLogin(HttpServletRequest)} 在解析出 baseUrl 后设置）。
     */
    public static Map<String, String> copyAppHeaders(HttpServletRequest request) {
        Map<String, String> headers = new HashMap<>();
        String[] names = {"X-App-Code", "X-App-Timestamp", "X-App-Sign"};
        for (String name : names) {
            String value = request.getHeader(name);
            if (StringUtils.isNotBlank(value)) {
                headers.put(name, value);
            }
        }
        String appCode = request.getHeader("X-App-Code");
        if (StringUtils.isNotBlank(appCode)) {
            String ticketHeader = "X-App-Ticket-" + appCode;
            String ticket = request.getHeader(ticketHeader);
            if (StringUtils.isNotBlank(ticket)) {
                headers.put(ticketHeader, ticket);
            }
        }
        return headers;
    }

    /**
     * 调用商城用户认证接口，请求头从 request 中拷贝 X-App-*，并设置 X-System-Host。
     *
     * @param request 当前请求（需包含 X-App-Code 等；X-System-Host 可选，存在时须落在配置允许范围内）
     * @return 成功时返回 data 对象（Map），失败或无 data 返回 null
     * @throws InvalidNewxSystemHostException 当带 X-System-Host 但不在配置的 host 白名单内
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> selMemberByLogin(HttpServletRequest request) {
        List<String> baseUrls = readBaseUrls();
        if (baseUrls.isEmpty()) {
            log.warn("[newx] baseUrl 未配置，key={}", CONFIG_BASE_URL);
            return null;
        }
        ResolvedBase resolved = resolveBaseUrlAndXSystemHost(request, baseUrls);
        String url = stripTrailingSlash(resolved.baseUrl) + PATH;
        Map<String, String> headers = copyAppHeaders(request);
        headers.put(HEADER_X_SYSTEM_HOST, resolved.xSystemHostForOutbound);
        if (!headers.containsKey("X-App-Code")) {
            log.warn("[newx] 缺少 X-App-Code 等请求头");
            return null;
        }
        try {
            String body = "{}";
            String response = HttpClientService.doPostJson(url, headers, body, DEFAULT_TIMEOUT_SECONDS);
            if (StringUtils.isBlank(response)) {
                return null;
            }
            JSONObject json = JSONObject.parseObject(response);
            if (json == null || json.getIntValue(Constants.CODE, -1) != 0) {
                log.warn("[newx] 认证接口返回非成功: {}，headers参数：{}", response, headers);
                return null;
            }
            Object data = json.get(Constants.DATA);
            if (data instanceof Map) {
                return (Map<String, Object>) data;
            }
            return null;
        } catch (RuntimeException e) {
            log.warn("[newx] 调用 selMemberByLogin 异常: {}", e.getMessage());
            return null;
        }
    }

    private static final class ResolvedBase {
        private final String baseUrl;
        private final String xSystemHostForOutbound;

        private ResolvedBase(String baseUrl, String xSystemHostForOutbound) {
            this.baseUrl = baseUrl;
            this.xSystemHostForOutbound = xSystemHostForOutbound;
        }
    }

    /**
     * 解析实际调用的根地址与对下游的 {@code X-System-Host} 值。
     * <p>规则：</p>
     * <ol>
     *   <li>未传 {@code X-System-Host}：使用 {@code newx.member.api.baseUrl} 拆出列表的<strong>第一个</strong>根地址，对外 {@code X-System-Host} 为其 host。</li>
     *   <li>已传 {@code X-System-Host}：其值（去首尾空白后）须与<strong>某个</strong>已配置根地址解析出的 host 一致（仅大小写可不同），否则为非法请求。</li>
     * </ol>
     */
    private ResolvedBase resolveBaseUrlAndXSystemHost(HttpServletRequest request, List<String> baseUrls) {
        String firstBase = baseUrls.get(0);
        String firstHost = hostOfBaseUrl(firstBase);
        String incoming = request.getHeader(HEADER_X_SYSTEM_HOST);
        if (StringUtils.isBlank(incoming)) {
            if (StringUtils.isBlank(firstHost)) {
                log.warn("[newx] 首个 baseUrl 无法解析 host: {}", firstBase);
                throw new InvalidNewxSystemHostException("未配置可解析的默认 baseUrl host，且未传 X-System-Host");
            }
            return new ResolvedBase(stripTrailingSlash(firstBase), firstHost);
        }
        String value = incoming.trim();
        for (String base : baseUrls) {
            String h = hostOfBaseUrl(base);
            if (h != null && h.equalsIgnoreCase(value)) {
                return new ResolvedBase(stripTrailingSlash(base), value);
            }
        }
        throw new InvalidNewxSystemHostException("X-System-Host 不在配置范围内: " + value);
    }

    /**
     * 从 Apollo 读取并拆分 {@link #CONFIG_BASE_URL}，列表中第一个为默认根地址，无配置时返回空列表。
     */
    private List<String> readBaseUrls() {
        String raw = ConfigService.getAppConfig().getProperty(CONFIG_BASE_URL, "");
        if (StringUtils.isBlank(raw)) {
            return Collections.emptyList();
        }
        List<String> out = new ArrayList<>();
        for (String p : StringUtils.split(raw, ',')) {
            if (p != null) {
                String t = p.trim();
                if (!t.isEmpty()) {
                    out.add(t);
                }
            }
        }
        return out;
    }

    private String hostOfBaseUrl(String baseUrl) {
        if (StringUtils.isBlank(baseUrl)) {
            return null;
        }
        try {
            URI u = URI.create(stripTrailingSlash(baseUrl));
            return u.getHost();
        } catch (RuntimeException e) {
            log.debug("[newx] 解析 baseUrl 失败: {}", baseUrl, e);
            return null;
        }
    }

    private static String stripTrailingSlash(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        int len = t.length();
        if (len > 1 && t.charAt(len - 1) == '/') {
            return t.substring(0, len - 1);
        }
        return t;
    }
}
