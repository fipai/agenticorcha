package com.fip.agenticorcha.console.integration.fip;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;

import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TraceIdInterceptorTest {

    private final TraceIdInterceptor interceptor = new TraceIdInterceptor();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void setsXRequestIdHeaderFromMdc() throws Exception {
        MDC.put(TraceIdInterceptor.MDC_KEY_REQUEST_ID, "req-abc-123");

        ClientHttpRequest request = mock(ClientHttpRequest.class);
        HttpHeaders headers = new HttpHeaders();
        when(request.getHeaders()).thenReturn(headers);

        ClientHttpResponse expected = mock(ClientHttpResponse.class);
        when(expected.getBody()).thenReturn(new ByteArrayInputStream(new byte[0]));

        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any())).thenReturn(expected);

        ClientHttpResponse actual = interceptor.intercept(request, new byte[0], execution);

        ArgumentCaptor<HttpHeaders> captor = ArgumentCaptor.forClass(HttpHeaders.class);
        org.mockito.Mockito.verify(request).getHeaders();
        assertThat(actual).isSameAs(expected);
        assertThat(headers.getFirst(TraceIdInterceptor.HEADER_REQUEST_ID)).isEqualTo("req-abc-123");
    }

    @Test
    void doesNotSetHeaderWhenMdcEmpty() throws Exception {
        MDC.clear();

        ClientHttpRequest request = mock(ClientHttpRequest.class);
        HttpHeaders headers = new HttpHeaders();
        when(request.getHeaders()).thenReturn(headers);

        ClientHttpResponse expected = mock(ClientHttpResponse.class);
        when(expected.getBody()).thenReturn(new ByteArrayInputStream(new byte[0]));

        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any())).thenReturn(expected);

        interceptor.intercept(request, new byte[0], execution);

        assertThat(headers.getFirst(TraceIdInterceptor.HEADER_REQUEST_ID)).isNull();
    }

    @Test
    void propagatesCorrelationHeaderAlongsideLegacyRequestId() throws Exception {
        MDC.put(TraceIdInterceptor.MDC_KEY_REQUEST_ID, "corr-xyz");

        ClientHttpRequest request = mock(ClientHttpRequest.class);
        HttpHeaders headers = new HttpHeaders();
        when(request.getHeaders()).thenReturn(headers);
        ClientHttpResponse expected = mock(ClientHttpResponse.class);
        when(expected.getBody()).thenReturn(new ByteArrayInputStream(new byte[0]));
        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any())).thenReturn(expected);

        interceptor.intercept(request, new byte[0], execution);

        assertThat(headers.getFirst(TraceIdInterceptor.HEADER_CORRELATION_ID)).isEqualTo("corr-xyz");
        assertThat(headers.getFirst(TraceIdInterceptor.HEADER_REQUEST_ID)).isEqualTo("corr-xyz");
    }
}
