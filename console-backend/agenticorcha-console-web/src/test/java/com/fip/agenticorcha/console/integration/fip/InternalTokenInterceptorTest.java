package com.fip.agenticorcha.console.integration.fip;

import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.ByteArrayInputStream;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InternalTokenInterceptorTest {

    private final FipInternalTokenProvider tokenProvider = new FipInternalTokenProvider("secret-token-xyz");
    private final InternalTokenInterceptor interceptor = new InternalTokenInterceptor(tokenProvider);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void setsAllHeadersWhenPrincipalAndTokenPresent() throws Exception {
        UserPrincipal principal = new UserPrincipal(
                "u-42", "alice", "t-7",
                Set.of("admin"), Set.of(), Set.of("agenticorcha"), "JWT",
                "Alice", "", "");
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());
        SecurityContextHolder.getContext().setAuthentication(auth);

        ClientHttpRequest request = mock(ClientHttpRequest.class);
        HttpHeaders headers = new HttpHeaders();
        when(request.getHeaders()).thenReturn(headers);

        ClientHttpResponse expected = mock(ClientHttpResponse.class);
        when(expected.getBody()).thenReturn(new ByteArrayInputStream(new byte[0]));

        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any())).thenReturn(expected);

        interceptor.intercept(request, new byte[0], execution);

        assertThat(headers.getFirst(InternalTokenInterceptor.HEADER_INTERNAL_TOKEN)).isEqualTo("secret-token-xyz");
        assertThat(headers.getFirst(InternalTokenInterceptor.HEADER_TENANT_ID)).isEqualTo("t-7");
        assertThat(headers.getFirst(InternalTokenInterceptor.HEADER_USER_ID)).isEqualTo("u-42");
    }

    @Test
    void setsOnlyInternalTokenWhenNoSecurityContext() throws Exception {
        ClientHttpRequest request = mock(ClientHttpRequest.class);
        HttpHeaders headers = new HttpHeaders();
        when(request.getHeaders()).thenReturn(headers);

        ClientHttpResponse expected = mock(ClientHttpResponse.class);
        when(expected.getBody()).thenReturn(new ByteArrayInputStream(new byte[0]));

        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any())).thenReturn(expected);

        interceptor.intercept(request, new byte[0], execution);

        assertThat(headers.getFirst(InternalTokenInterceptor.HEADER_INTERNAL_TOKEN)).isEqualTo("secret-token-xyz");
        assertThat(headers.getFirst(InternalTokenInterceptor.HEADER_TENANT_ID)).isNull();
        assertThat(headers.getFirst(InternalTokenInterceptor.HEADER_USER_ID)).isNull();
    }

    @Test
    void skipsInternalTokenWhenTokenEmpty() throws Exception {
        InternalTokenInterceptor noTokenInterceptor = new InternalTokenInterceptor(new FipInternalTokenProvider(""));

        ClientHttpRequest request = mock(ClientHttpRequest.class);
        HttpHeaders headers = new HttpHeaders();
        when(request.getHeaders()).thenReturn(headers);

        ClientHttpResponse expected = mock(ClientHttpResponse.class);
        when(expected.getBody()).thenReturn(new ByteArrayInputStream(new byte[0]));

        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any())).thenReturn(expected);

        noTokenInterceptor.intercept(request, new byte[0], execution);

        assertThat(headers.getFirst(InternalTokenInterceptor.HEADER_INTERNAL_TOKEN)).isNull();
    }
}
