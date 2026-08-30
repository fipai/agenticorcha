package com.nxin.agenticorcha.console.integration.fip;

import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class InternalTokenInterceptor implements ClientHttpRequestInterceptor {

    public static final String HEADER_INTERNAL_TOKEN = "X-Internal-Token";
    public static final String HEADER_TENANT_ID = "X-Tenant-Id";
    public static final String HEADER_USER_ID = "X-User-Id";

    private final FipInternalTokenProvider tokenProvider;

    public InternalTokenInterceptor(FipInternalTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        String token = tokenProvider.currentToken();
        if (token != null && !token.isBlank()) {
            request.getHeaders().set(HEADER_INTERNAL_TOKEN, token);
        }
        UserPrincipal principal = currentPrincipal();
        if (principal != null) {
            if (principal.tenantId() != null) {
                request.getHeaders().set(HEADER_TENANT_ID, principal.tenantId());
            }
            if (principal.userId() != null) {
                request.getHeaders().set(HEADER_USER_ID, principal.userId());
            }
        }
        return execution.execute(request, body);
    }

    private UserPrincipal currentPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return null;
        }
        Object p = auth.getPrincipal();
        return p instanceof UserPrincipal up ? up : null;
    }
}
