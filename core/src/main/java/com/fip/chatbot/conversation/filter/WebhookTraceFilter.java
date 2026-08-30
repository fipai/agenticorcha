package com.nxin.chatbot.conversation.filter;

import com.nxin.chatbot.common.utils.IpUtils;
import com.nxin.chatbot.conversation.support.WebhookTraceSupport;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * webhook 到达 Servlet 时打一条日志，早于 JSON 反序列化与 Controller。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class WebhookTraceFilter extends OncePerRequestFilter {

    private static final Set<String> WEBHOOK_URIS = Set.of(
            "/api/con/chat/v1/webhooks/rest/webhook",
            "/api/ex/chat/v1/webhooks/rest/webhook",
            "/api/con/bypass/v1/webhooks/rest/webhook"
    );

    private final WebhookTraceSupport webhookTraceSupport;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !WEBHOOK_URIS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        webhookTraceSupport.beginHttpRequest(request);
        try {
            log.info("[webhook-ingress] uri={} ip={} referer={}",
                    request.getRequestURI(), IpUtils.getIpAddr(request), request.getHeader("Referer"));
            filterChain.doFilter(request, response);
        } finally {
            webhookTraceSupport.clear();
        }
    }
}
