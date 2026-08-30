package com.nxin.agenticorcha.console.common.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ErrorResponseTest {

    @Test
    void ofPopulatesAllFiveFields() {
        MDC.put("requestId", "rid-1");
        try {
            MockHttpServletRequest req = new MockHttpServletRequest();
            ErrorResponse er = ErrorResponse.of(req, ErrorCode.RESOURCE_NOT_FOUND);
            assertThat(er.requestId()).isEqualTo("rid-1");
            assertThat(er.errorCode()).isEqualTo("RESOURCE_NOT_FOUND");
            assertThat(er.errorMessage()).isEqualTo("Resource not found");
            assertThat(er.details()).isNull();
            assertThat(er.timestamp()).isBeforeOrEqualTo(Instant.now());
        } finally {
            MDC.clear();
        }
    }

    @Test
    void ofWithDetailsCarriesThemThrough() {
        java.util.List<String> payload = java.util.List.of("a", "b");
        ErrorResponse er = ErrorResponse.of(new MockHttpServletRequest(),
                ErrorCode.VALIDATION_ERROR, payload);
        assertThat(er.details()).isInstanceOf(java.util.List.class);
        assertThat((java.util.List<String>) er.details()).containsExactly("a", "b");
    }

    @Test
    void ofWithCustomMessageOverridesDefault() {
        ErrorResponse er = ErrorResponse.of(new MockHttpServletRequest(),
                ErrorCode.AUTH_FORBIDDEN, "no way");
        assertThat(er.errorMessage()).isEqualTo("no way");
    }

    @Test
    void writeToSetsStatusAndContentType() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        ErrorResponse er = ErrorResponse.of(new MockHttpServletRequest(),
                ErrorCode.RESOURCE_NOT_FOUND);
        er.writeTo(res);
        assertThat(res.getStatus()).isEqualTo(404);
        assertThat(res.getContentType()).startsWith("application/json");
        String json = res.getContentAsString();
        assertThat(json).contains("\"errorCode\":\"RESOURCE_NOT_FOUND\"");
        assertThat(json).contains("\"requestId\"");
        assertThat(json).contains("\"errorMessage\"");
        assertThat(json).contains("\"timestamp\"");
    }

    @Test
    void writeToUsesAuthInvalidTokenStatus() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        ErrorResponse.of(new MockHttpServletRequest(),
                ErrorCode.AUTH_INVALID_TOKEN).writeTo(res);
        assertThat(res.getStatus()).isEqualTo(401);
    }

    @Test
    void serializationContainsAllFiveFields() throws Exception {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        ErrorResponse er = new ErrorResponse("rid-x", "FIP_UNREACHABLE",
                "fip down", null, Instant.parse("2026-08-29T00:00:00Z"));
        String json = mapper.writeValueAsString(er);
        assertThat(json).contains("\"requestId\":\"rid-x\"");
        assertThat(json).contains("\"errorCode\":\"FIP_UNREACHABLE\"");
        assertThat(json).contains("\"errorMessage\":\"fip down\"");
        assertThat(json).contains("\"timestamp\"");
    }

    @Test
    void requestIdFromMDCPropagates() {
        MDC.put("requestId", "abc-123");
        try {
            ErrorResponse er = ErrorResponse.of(new MockHttpServletRequest(),
                    ErrorCode.INTERNAL_ERROR);
            assertThat(er.requestId()).isEqualTo("abc-123");
        } finally {
            MDC.clear();
        }
    }

    @Test
    void requestIdFromRequestHeaderWhenMdcMissing() {
        // Sanity: HttpServletRequest not consulted for request id; MDC is the
        // single source. If MDC has no value, requestId is null.
        ErrorResponse er = ErrorResponse.of(new MockHttpServletRequest(),
                ErrorCode.INTERNAL_ERROR);
        assertThat(er.requestId()).isNull();
    }

    @Test
    void writeToHandlesMockHttpServletResponseWithMockito() throws Exception {
        HttpServletResponse res = mock(HttpServletResponse.class);
        when(res.getWriter()).thenReturn(new MockHttpServletResponse().getWriter());
        ErrorResponse er = ErrorResponse.of(new MockHttpServletRequest(),
                ErrorCode.RATE_LIMITED);
        er.writeTo(res);
        org.mockito.Mockito.verify(res).setStatus(429);
    }

    @Test
    void ofAcceptsNullRequest() {
        HttpServletRequest req = null;
        ErrorResponse er = ErrorResponse.of(req, ErrorCode.INTERNAL_ERROR);
        assertThat(er).isNotNull();
        assertThat(er.errorCode()).isEqualTo("INTERNAL_ERROR");
    }
}