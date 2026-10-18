package com.fip.agenticorcha.console.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void honorsIncomingRequestIdHeader() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(TraceIdFilter.HEADER, "abc-123");
        MockHttpServletResponse res = new MockHttpServletResponse();

        AtomicReference<String> seenInChain = new AtomicReference<>();
        FilterChain chain = (request, response) -> seenInChain.set(MDC.get("requestId"));

        filter.doFilter(req, res, chain);

        assertThat(seenInChain.get()).isEqualTo("abc-123");
        assertThat(res.getHeader(TraceIdFilter.HEADER)).isEqualTo("abc-123");
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void generatesRequestIdWhenHeaderAbsent() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        MockHttpServletResponse res = new MockHttpServletResponse();

        AtomicReference<String> seenInChain = new AtomicReference<>();
        FilterChain chain = (request, response) -> seenInChain.set(MDC.get("requestId"));

        filter.doFilter(req, res, chain);

        assertThat(seenInChain.get()).isNotBlank();
        assertThat(res.getHeader(TraceIdFilter.HEADER)).isEqualTo(seenInChain.get());
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void mdcClearedAfterFilterCompletes() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(TraceIdFilter.HEADER, "cleanup-test");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, new MockFilterChain());
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void mdcClearedEvenWhenChainThrows() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(TraceIdFilter.HEADER, "exception-test");
        MockHttpServletResponse res = new MockHttpServletResponse();

        FilterChain throwingChain = (r, s) -> {
            assertThat(MDC.get("requestId")).isEqualTo("exception-test");
            throw new ServletException("boom");
        };

        try {
            filter.doFilter(req, res, throwingChain);
        } catch (ServletException expected) {
            // expected
        } catch (IOException expected) {
            // also accepted; we still want to assert MDC was cleared
        }
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void blankHeaderTreatedAsAbsent() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(TraceIdFilter.HEADER, "   ");
        MockHttpServletResponse res = new MockHttpServletResponse();

        AtomicReference<String> seen = new AtomicReference<>();
        FilterChain chain = (request, response) -> seen.set(MDC.get("requestId"));

        filter.doFilter(req, res, chain);
        assertThat(seen.get()).isNotBlank();
        assertThat(seen.get()).isNotEqualTo("   ");
    }

    @Test
    void mdcKeyNameIsRequestId() {
        assertThat(TraceIdFilter.MDC_KEY).isEqualTo("requestId");
        assertThat(TraceIdFilter.HEADER).isEqualTo("X-Request-Id");
    }

    @Test
    void requestAttributeAlsoSetForDownstreamConsumers() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(TraceIdFilter.HEADER, "attr-test");
        MockHttpServletResponse res = new MockHttpServletResponse();

        AtomicReference<Object> seen = new AtomicReference<>();
        FilterChain chain = (request, response) ->
                seen.set(((jakarta.servlet.http.HttpServletRequest) request)
                        .getAttribute(TraceIdFilter.REQUEST_ID_ATTR));

        filter.doFilter(req, res, chain);
        assertThat(seen.get()).isEqualTo("attr-test");
        assertThat(res.getHeader(TraceIdFilter.HEADER)).isEqualTo("attr-test");
    }

    @Test
    void nullHeaderIsHandled() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        assertThat(res.getHeader(TraceIdFilter.HEADER)).isNotBlank();
    }

    @Test
    void honorsCorrelationHeaderAndKeepsLegacyRequestIdAlias() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(TraceIdFilter.CORRELATION_HEADER, "corr-123");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, new MockFilterChain());

        assertThat(res.getHeader(TraceIdFilter.CORRELATION_HEADER)).isEqualTo("corr-123");
        assertThat(res.getHeader(TraceIdFilter.HEADER)).isEqualTo("corr-123");
    }

    @Test
    void rejectsUnsafeCorrelationHeaderAndGeneratesSafeResponseId() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(TraceIdFilter.CORRELATION_HEADER, "bad value");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, new MockFilterChain());

        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(res.getHeader(TraceIdFilter.CORRELATION_HEADER)).isNotEqualTo("bad value");
        assertThat(res.getHeader(TraceIdFilter.CORRELATION_HEADER)).matches("[0-9a-f-]{36}");
    }
}
