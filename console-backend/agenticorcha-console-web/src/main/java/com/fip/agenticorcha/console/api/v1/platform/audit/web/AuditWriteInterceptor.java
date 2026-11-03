package com.fip.agenticorcha.console.api.v1.platform.audit.web;

import com.fip.agenticorcha.console.api.v1.platform.audit.service.AuditWriter;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;
import java.util.Set;

/**
 * Records every mutating {@code /api/v1/**} request into {@code audit_logs}.
 *
 * <p>The audit surface used to have a reader but no writer, so the table
 * could only ever be empty. This interceptor closes that gap: after the
 * response is complete it records who did what, to which resource, from
 * where, and whether it succeeded.
 *
 * <p>Recording happens in {@code afterCompletion} so the outcome (HTTP
 * status) is known and the business response is never delayed by the
 * audit insert failing.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuditWriteInterceptor implements HandlerInterceptor {

    /** Path segments that describe an operation rather than a collection. */
    private static final Set<String> ACTION_VERBS = Set.of(
            "retry", "cancel", "approve", "reject", "submit-decision",
            "read", "read-all", "reload-config", "start", "stop",
            "publish", "check", "webhook", "rollback");

    private static final String API_PREFIX = "/api/v1/";

    private final AuditWriter auditWriter;

    @Override
    public void afterCompletion(HttpServletRequest request,
                                HttpServletResponse response,
                                Object handler,
                                Exception ex) {
        try {
            if (!(handler instanceof HandlerMethod)) {
                return;
            }
            String method = request.getMethod();
            String pattern = pattern(request);
            if (pattern == null) {
                return;
            }
            String action = resolveAction(method, pattern);
            if (action == null) {
                return;
            }
            int status = response.getStatus();
            String outcome = (ex == null && status < 400)
                    ? AuditWriter.OUTCOME_SUCCESS : AuditWriter.OUTCOME_FAILURE;
            auditWriter.record(
                    action,
                    resource(pattern),
                    resourceId(request),
                    principal(),
                    clientIp(request),
                    request.getHeader("User-Agent"),
                    outcome);
        } catch (Exception e) {
            log.warn("audit interceptor failed uri={}: {}", request.getRequestURI(), e.getMessage());
        }
    }

    /**
     * Maps the HTTP method (and, for POST/PUT, the trailing operation
     * segment) onto the action vocabulary. Returns null when the request
     * is not worth auditing (plain reads).
     */
    private static String resolveAction(String method, String pattern) {
        if (pattern.endsWith("/audit/export")) {
            return "export";
        }
        return switch (method) {
            case "POST" -> {
                String last = lastLiteralSegment(pattern);
                yield last != null && ACTION_VERBS.contains(last) ? last : "create";
            }
            case "PUT", "PATCH" -> {
                String last = lastLiteralSegment(pattern);
                yield last != null && ACTION_VERBS.contains(last) ? last : "update";
            }
            case "DELETE" -> "delete";
            default -> null;
        };
    }

    /** The matched route template, e.g. {@code /api/v1/agents/{id}/toggle}. */
    private static String pattern(HttpServletRequest request) {
        Object attr = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return attr instanceof String s ? s : null;
    }

    /** Route template without the {@code /api/v1/} prefix. */
    private static String resource(String pattern) {
        if (pattern.startsWith(API_PREFIX)) {
            return pattern.substring(API_PREFIX.length());
        }
        return pattern;
    }

    /** The first path variable in the template — the primary target id. */
    private static String resourceId(HttpServletRequest request) {
        Object attr = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(attr instanceof Map<?, ?> vars) || vars.isEmpty()) {
            return null;
        }
        for (Map.Entry<?, ?> entry : vars.entrySet()) {
            if (entry.getValue() != null) {
                return String.valueOf(entry.getValue());
            }
        }
        return null;
    }

    /**
     * Last path segment of the template, but only when it is a literal
     * (not a {@code {placeholder}}) — placeholders carry the id, not the
     * operation.
     */
    private static String lastLiteralSegment(String pattern) {
        int slash = pattern.lastIndexOf('/');
        if (slash < 0 || slash == pattern.length() - 1) {
            return null;
        }
        String last = pattern.substring(slash + 1);
        return last.startsWith("{") ? null : last;
    }

    private static UserPrincipal principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return null;
        }
        Object p = auth.getPrincipal();
        return p instanceof UserPrincipal up ? up : null;
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        return request.getRemoteAddr();
    }
}
