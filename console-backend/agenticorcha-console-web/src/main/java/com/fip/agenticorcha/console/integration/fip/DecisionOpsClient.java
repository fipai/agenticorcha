package com.fip.agenticorcha.console.integration.fip;

import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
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
    private final FipInternalTokenProvider internalTokenProvider;

    public DecisionOpsClient(@Qualifier("decisionOpsRestTemplate") RestTemplate rest,
                             FipInternalTokenProvider internalTokenProvider) {
        this.rest = rest;
        this.internalTokenProvider = internalTokenProvider;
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

    // ---- 内部服务身份（审批门禁作业用） ----

    /**
     * 建案 —— 内部服务身份，不带用户 JWT。
     *
     * <p>后台作业没有用户上下文，带用户令牌反而会让 DecisionOps 的
     * {@code requested_by} 冒充某个真人。这里用共享密钥表明「是服务在说话」。
     *
     * <p><b>刻意不加 {@code @Retry} / {@code @CircuitBreaker}</b>：审批作业本身就是重试机制
     * （下一轮还会再提一次，且幂等键固定）。再叠一层重试，只会让一轮作业多花几倍时间。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> createInternalCase(String tenantUuid, String idempotencyKey,
                                                   Map<String, Object> body) {
        Map<String, Object> result = rest.postForObject(
                "/api/internal/cases",
                new HttpEntity<>(body, internalHeaders(tenantUuid, idempotencyKey)), Map.class);
        return result == null ? Map.of() : result;
    }

    /** 建决策 —— 内部服务身份。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> createInternalDecision(String tenantUuid, UUID caseId,
                                                       String idempotencyKey, Map<String, Object> body) {
        Map<String, Object> result = rest.postForObject(
                "/api/internal/cases/{caseId}/decisions",
                new HttpEntity<>(body, internalHeaders(tenantUuid, idempotencyKey)), Map.class, caseId);
        return result == null ? Map.of() : result;
    }

    /** 读决策状态 —— 内部服务身份。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getInternalDecision(String tenantUuid, Long decisionId) {
        HttpHeaders headers = internalHeaders(tenantUuid, null);
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        Map<String, Object> result = rest.exchange(
                "/api/internal/decisions/{id}", HttpMethod.GET,
                new HttpEntity<>(headers), Map.class, decisionId).getBody();
        return result == null ? Map.of() : result;
    }

    /**
     * 内部调用的头。
     *
     * <p>{@code X-Internal-Token} 必须自己加 —— {@code decisionOpsRestTemplate} 只挂了
     * {@code traceIdInterceptor}，没挂 {@code InternalTokenInterceptor}。
     *
     * <p>{@code X-Tenant-Id} 这里传的是 <b>UUID</b>：{@code InternalTokenInterceptor} 发的是
     * slug（{@code principal.tenantId()}），而 DecisionOps 只认真 UUID。
     */
    private HttpHeaders internalHeaders(String tenantUuid, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Internal-Token", internalTokenProvider.currentToken());
        headers.set("X-Tenant-Id", tenantUuid);
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            headers.set("Idempotency-Key", idempotencyKey);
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
