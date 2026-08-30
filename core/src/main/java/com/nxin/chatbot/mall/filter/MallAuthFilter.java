package com.nxin.chatbot.mall.filter;

import com.alibaba.fastjson2.JSON;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.mall.client.InvalidNewxSystemHostException;
import com.nxin.chatbot.mall.client.NewxMemberApiClient;
import com.nxin.chatbot.mall.converter.NewxMemberToUserVoConverter;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.UserVo;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 商城用户独立认证 Filter。
 * 仅处理路径以 /api/ex/ 开头的请求；当请求头 systemId=100 时，调用商城用户认证接口，
 * 将用户信息写入 request attribute 并可选缓存；未取到用户则 code=10011；
 * X-System-Host 与配置白名单不符则 code=10012（非法请求）。
 *
 * @author agenticorcha-console-service
 */
@Slf4j
public class MallAuthFilter extends OncePerRequestFilter {

    public static final String REQUEST_ATTR_EX_LOGIN_USER = "exLoginUser";
    private static final String URL_PREFIX = "/api/ex/";
    private static final String HEADER_SYSTEM_ID = "systemId";
    private static final String SYSTEM_ID_MALL = "100";
    private static final String CONFIG_CACHE_MINUTES = "newx.member.api.cacheMinutes";
    private static final int DEFAULT_CACHE_MINUTES = 30;

    private final NewxMemberApiClient newxMemberApiClient;
    private final RedisService redisService;

    public MallAuthFilter(NewxMemberApiClient newxMemberApiClient, RedisService redisService) {
        this.newxMemberApiClient = newxMemberApiClient;
        this.redisService = redisService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri == null || !uri.startsWith(URL_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String systemId = request.getHeader(HEADER_SYSTEM_ID);
        if (!SYSTEM_ID_MALL.equals(systemId)) {
            filterChain.doFilter(request, response);
            return;
        }
        String appCode = request.getHeader("X-App-Code");
        String ticketHeader = appCode != null ? "X-App-Ticket-" + appCode : null;
        String token = ticketHeader != null ? request.getHeader(ticketHeader) : null;
        if (token == null || token.isEmpty()) {
            sendUnLogin(response);
            return;
        }
        UserVo userVo = getFromCache(token);
        if (userVo == null) {
            Map<String, Object> memberData;
            try {
                memberData = newxMemberApiClient.selMemberByLogin(request);
            } catch (InvalidNewxSystemHostException e) {
                log.warn("[newx] {}", e.getMessage());
                sendIllegalRequest(response);
                return;
            }
            userVo = memberData != null ? NewxMemberToUserVoConverter.toUserVo(memberData) : null;
            if (userVo == null) {
                sendUnLogin(response);
                return;
            }
            putCache(token, userVo);
        }
        
        request.setAttribute(REQUEST_ATTR_EX_LOGIN_USER, userVo);
        filterChain.doFilter(request, response);
    }

    private UserVo getFromCache(String token) {
        Object value = redisService.get(buildCacheKey(token));
        if (value instanceof UserVo) {
            return (UserVo) value;
        }
        return null;
    }

    private void putCache(String token, UserVo userVo) {
        int minutes = ConfigService.getAppConfig().getIntProperty(CONFIG_CACHE_MINUTES, DEFAULT_CACHE_MINUTES);
        redisService.set(buildCacheKey(token), userVo, (long) minutes, TimeUnit.MINUTES);
    }

    private String buildCacheKey(String token) {
        return "mall:ex:user:" + token;
    }

    private void sendUnLogin(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String body = JSON.toJSONString(Map.of(
                "code", Constants.UN_LOGIN_CODE,
                "msg", Constants.UN_LOGIN
        ));
        response.getWriter().write(body);
    }

    private void sendIllegalRequest(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String body = JSON.toJSONString(Map.of(
                "code", Constants.ILLEGAL_REQUEST_CODE,
                "msg", Constants.ILLEGAL_REQUEST
        ));
        response.getWriter().write(body);
    }
}
