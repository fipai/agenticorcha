package com.fip.agenticorcha.console.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.regex.Pattern;
import java.util.UUID;

/**
 * Populates MDC with the request id ({@code requestId} key) so log lines and
 * error envelopes can be correlated. Echoes the id back on the response as
 * {@code X-Request-Id}. Always clears MDC in {@code finally} so request state
 * never leaks across servlet threads.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_ATTR = "requestId";
    public static final String HEADER = "X-Request-Id";
    public static final String CORRELATION_HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "requestId";
    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9._:-]{1,128}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String incoming = request.getHeader(CORRELATION_HEADER);
        if (incoming == null || incoming.isBlank()) {
            incoming = request.getHeader(HEADER);
        }
        if (incoming != null && !incoming.isBlank() && !SAFE_ID.matcher(incoming).matches()) {
            String safeRequestId = UUID.randomUUID().toString();
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.setContentType("application/json;charset=utf-8");
            response.setHeader(CORRELATION_HEADER, safeRequestId);
            response.setHeader(HEADER, safeRequestId);
            response.getWriter().write(
                    "{\"error\":\"Correlation ID is invalid\",\"code\":\"CORRELATION_ID_INVALID\","
                            + "\"details\":{},\"request_id\":\"" + safeRequestId + "\"}");
            return;
        }
        String requestId = (incoming != null && !incoming.isBlank())
                ? incoming
                : UUID.randomUUID().toString();
        request.setAttribute(REQUEST_ID_ATTR, requestId);
        request.setAttribute("correlationId", requestId);
        MDC.put(MDC_KEY, requestId);
        response.setHeader(HEADER, requestId);
        response.setHeader(CORRELATION_HEADER, requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.clear();
        }
    }
}
