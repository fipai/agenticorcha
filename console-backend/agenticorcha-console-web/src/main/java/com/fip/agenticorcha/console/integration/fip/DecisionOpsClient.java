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

    /** Open one governed RSI iteration for a DecisionOps Case. */
    @CircuitBreaker(name = "fip-unified", fallbackMethod = "openIterationFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> openIteration(UserPrincipal principal, UUID caseId,
                                              int iterationNumber, String idempotencyKey) {
        HttpHeaders headers = headers(principal, idempotencyKey);
        Map<String, Object> body = Map.of("iterationNumber", iterationNumber);
        Map<String, Object> result = rest.postForObject(
                "/api/cases/{caseId}/iterations",
                new HttpEntity<>(body, headers), Map.class, caseId);
        return result == null ? Map.of() : result;
    }

    /** Record an AgenticOrcha-generated improvement proposal on an iteration. */
    @CircuitBreaker(name = "fip-unified", fallbackMethod = "recordProposalFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> recordProposal(UserPrincipal principal, UUID caseId,
                                               UUID iterationId, Map<String, Object> proposal) {
        HttpHeaders headers = headers(principal, null);
        Map<String, Object> result = rest.postForObject(
                "/api/cases/{caseId}/iterations/{iterationId}/proposal",
                new HttpEntity<>(Map.of("payload", proposal), headers), Map.class,
                caseId, iterationId);
        return result == null ? Map.of() : result;
    }

    /** Advance an iteration through a named, server-validated lifecycle action. */
    @CircuitBreaker(name = "fip-unified", fallbackMethod = "transitionIterationFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> transitionIteration(UserPrincipal principal, UUID caseId,
                                                    UUID iterationId, String action) {
        return transitionIteration(principal, caseId, iterationId, action, null);
    }

    /** Advance an iteration with a caller-owned idempotency key. */
    @CircuitBreaker(name = "fip-unified", fallbackMethod = "transitionIterationWithKeyFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> transitionIteration(UserPrincipal principal, UUID caseId,
                                                    UUID iterationId, String action,
                                                    String idempotencyKey) {
        HttpHeaders headers = headers(principal, idempotencyKey);
        Map<String, Object> result = rest.postForObject(
                "/api/cases/{caseId}/iterations/{iterationId}/transition",
                new HttpEntity<>(Map.of("action", action), headers), Map.class,
                caseId, iterationId);
        return result == null ? Map.of() : result;
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createDecisionFallback(UserPrincipal principal, UUID caseId,
                                                        String idempotencyKey, Map<String, Object> body,
                                                        Throwable t) {
        throw FipFallbacks.translate("createDecision(" + caseId + ")", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> openIterationFallback(UserPrincipal principal, UUID caseId,
                                                       int iterationNumber, String idempotencyKey,
                                                       Throwable t) {
        throw FipFallbacks.translate("openIteration(" + caseId + ")", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> recordProposalFallback(UserPrincipal principal, UUID caseId,
                                                       UUID iterationId, Map<String, Object> proposal,
                                                       Throwable t) {
        throw FipFallbacks.translate("recordProposal(" + iterationId + ")", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> transitionIterationFallback(UserPrincipal principal, UUID caseId,
                                                             UUID iterationId, String action,
                                                             Throwable t) {
        throw FipFallbacks.translate("transitionIteration(" + iterationId + ")", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> transitionIterationWithKeyFallback(UserPrincipal principal, UUID caseId,
                                                                    UUID iterationId, String action,
                                                                    String idempotencyKey, Throwable t) {
        throw FipFallbacks.translate("transitionIteration(" + iterationId + ")", t);
    }

    private HttpHeaders headers(UserPrincipal principal, String idempotencyKey) {
        UUID tenantId;
        try {
            tenantId = UUID.fromString(principal.tenantUuid());
        } catch (RuntimeException ex) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "DecisionOps requires tenant_uuid claim", ex);
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(bearerToken());
        headers.set("X-Tenant-Id", tenantId.toString());
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            headers.set("Idempotency-Key", idempotencyKey.trim());
        }
        return headers;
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
