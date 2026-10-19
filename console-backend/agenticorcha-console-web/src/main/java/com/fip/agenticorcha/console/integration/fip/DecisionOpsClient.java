package com.fip.agenticorcha.console.integration.fip;

import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Map;
import java.util.UUID;

@Component
public class DecisionOpsClient {
    private final RestTemplate rest;

    public DecisionOpsClient(@Qualifier("decisionOpsRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "createDecisionFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createDecision(UserPrincipal principal, UUID caseId,
                                               String idempotencyKey, Map<String, Object> body) {
        UUID tenantId;
        try {
            tenantId = UUID.fromString(principal.tenantUuid());
        } catch (RuntimeException ex) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "DecisionOps requires tenant_uuid claim", ex);
        }
        String bearer = bearerToken();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(bearer);
        headers.set("X-Tenant-Id", tenantId.toString());
        headers.set("Idempotency-Key", idempotencyKey);
        Map<String, Object> result = rest.postForObject(
                "/api/cases/{caseId}/decisions",
                new HttpEntity<>(body, headers), Map.class, caseId);
        return result == null ? Map.of() : result;
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createDecisionFallback(UserPrincipal principal, UUID caseId,
                                                        String idempotencyKey, Map<String, Object> body,
                                                        Throwable t) {
        throw FipFallbacks.translate("createDecision(" + caseId + ")", t);
    }

    private String bearerToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt) {
            return jwt.getToken().getTokenValue();
        }
        if (authentication != null && authentication.getCredentials() instanceof String token
                && !token.isBlank()) {
            return token;
        }
        throw new BizException(ErrorCode.AUTH_INVALID_TOKEN, "当前请求没有可转发的 JWT");
    }
}
