package com.fip.agenticorcha.console.api.v1.platform.audit.web;

import com.fip.agenticorcha.console.api.v1.platform.audit.service.AuditWriter;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * The audit table used to have a reader but no writer. These tests pin
 * down what the writer records: which action, which resource, who did
 * it, and whether it worked.
 */
@ExtendWith(MockitoExtension.class)
class AuditWriteInterceptorTest {

    @Mock
    private AuditWriter auditWriter;

    private AuditWriteInterceptor interceptor;

    /** Stand-in handler so the interceptor sees a HandlerMethod. */
    public static class DummyController {
        public void handle() {
        }
    }

    private static final HandlerMethod HANDLER = handlerMethod();

    private static HandlerMethod handlerMethod() {
        try {
            return new HandlerMethod(new DummyController(),
                    DummyController.class.getMethod("handle"));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    @BeforeEach
    void setUp() {
        interceptor = new AuditWriteInterceptor(auditWriter);
        UserPrincipal principal = new UserPrincipal(
                "u-1", "alice", "tenant-9", null,
                Set.of("admin"), Set.of("platform_admin"), Set.of("agenticorcha"),
                UserPrincipal.SOURCE_MOCK, "Alice", "", "");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, "token", principal.authorities()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest request(String method, String pattern, Map<String, String> vars) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, pattern);
        req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, pattern);
        if (vars != null) {
            req.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, vars);
        }
        req.addHeader("User-Agent", "unit-test-agent");
        return req;
    }

    private void fire(MockHttpServletRequest req, int status) {
        MockHttpServletResponse resp = new MockHttpServletResponse();
        resp.setStatus(status);
        interceptor.afterCompletion(req, resp, HANDLER, null);
    }

    @Test
    void postOnCollectionIsRecordedAsCreate() {
        fire(request("POST", "/api/v1/agents", null), 200);

        ArgumentCaptor<String> action = ArgumentCaptor.forClass(String.class);
        verify(auditWriter).record(action.capture(), eq("agents"), eq(null),
                any(UserPrincipal.class), any(), any(), eq(AuditWriter.OUTCOME_SUCCESS));
        assertThat(action.getValue()).isEqualTo("create");
    }

    @Test
    void postOnOperationSegmentUsesThatVerbAsAction() {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("id", "n-42");
        fire(request("POST", "/api/v1/notifications/{id}/read", vars), 200);

        verify(auditWriter).record(eq("read"), eq("notifications/{id}/read"), eq("n-42"),
                any(UserPrincipal.class), any(), any(), eq(AuditWriter.OUTCOME_SUCCESS));
    }

    @Test
    void putOnRollbackKeepsItsOwnVerb() {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("id", "v-7");
        fire(request("PUT", "/api/v1/runtime/versions/{id}/rollback", vars), 200);

        verify(auditWriter).record(eq("rollback"), eq("runtime/versions/{id}/rollback"), eq("v-7"),
                any(UserPrincipal.class), any(), any(), eq(AuditWriter.OUTCOME_SUCCESS));
    }

    @Test
    void putOnResourceIsRecordedAsUpdate() {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("id", "u-1");
        fire(request("PUT", "/api/v1/users/{id}", vars), 200);

        verify(auditWriter).record(eq("update"), eq("users/{id}"), eq("u-1"),
                any(UserPrincipal.class), any(), any(), eq(AuditWriter.OUTCOME_SUCCESS));
    }

    @Test
    void deleteIsRecordedWithTheTargetId() {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("id", "t-3");
        fire(request("DELETE", "/api/v1/tenants/{id}", vars), 200);

        verify(auditWriter).record(eq("delete"), eq("tenants/{id}"), eq("t-3"),
                any(UserPrincipal.class), any(), any(), eq(AuditWriter.OUTCOME_SUCCESS));
    }

    @Test
    void readsAreNotAudited() {
        fire(request("GET", "/api/v1/audit/logs", null), 200);
        fire(request("GET", "/api/v1/agents", null), 200);

        verify(auditWriter, never()).record(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void exportIsAuditedAsExport() {
        fire(request("GET", "/api/v1/audit/export", null), 200);

        verify(auditWriter).record(eq("export"), eq("audit/export"), eq(null),
                any(UserPrincipal.class), any(), any(), eq(AuditWriter.OUTCOME_SUCCESS));
    }

    @Test
    void errorStatusIsRecordedAsFailure() {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("id", "u-1");
        fire(request("PUT", "/api/v1/users/{id}", vars), 500);

        verify(auditWriter).record(eq("update"), eq("users/{id}"), eq("u-1"),
                any(UserPrincipal.class), any(), any(), eq(AuditWriter.OUTCOME_FAILURE));
    }

    @Test
    void clientIpComesFromForwardedHeader() {
        MockHttpServletRequest req = request("POST", "/api/v1/agents", null);
        req.addHeader("X-Forwarded-For", "203.0.113.9, 10.0.0.1");

        MockHttpServletResponse resp = new MockHttpServletResponse();
        interceptor.afterCompletion(req, resp, HANDLER, null);

        ArgumentCaptor<String> ip = ArgumentCaptor.forClass(String.class);
        verify(auditWriter).record(any(), any(), any(), any(), ip.capture(), any(), any());
        assertThat(ip.getValue()).isEqualTo("203.0.113.9");
    }

    @Test
    void nonHandlerRequestsAreIgnored() {
        MockHttpServletRequest req = request("POST", "/api/v1/agents", null);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        interceptor.afterCompletion(req, resp, new Object(), null);

        verify(auditWriter, never()).record(any(), any(), any(), any(), any(), any(), any());
    }
}
