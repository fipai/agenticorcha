package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * Write surface for fip's agent gateway: {@code POST/PUT/DELETE /api/v1/agents}.
 *
 * <p>Routes through {@code fipAgentRestTemplate} (breaker {@code fip-agent}).
 * Fallbacks use {@link FipFallbacks#translate} so 4xx from fip pass through to
 * {@code ApiV1ControllerAdvice} and surface as the right
 * {@link com.fip.agenticorcha.console.common.error.ErrorCode}; only network /
 * 5xx failures become {@code FIP_UNREACHABLE}.
 */
@Component
public class FipAgentWriteClient {

    private final RestTemplate rest;

    public FipAgentWriteClient(@Qualifier("fipAgentRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-agent", fallbackMethod = "createAgentFallback")
    @Retry(name = "fip-agent")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createAgent(Map<String, Object> body) {
        return rest.postForObject("/api/v1/agents", body, Map.class);
    }

    @CircuitBreaker(name = "fip-agent", fallbackMethod = "updateAgentFallback")
    @Retry(name = "fip-agent")
    @SuppressWarnings("unchecked")
    public Map<String, Object> updateAgent(String id, Map<String, Object> body) {
        return rest.exchange("/api/v1/agents/{id}", HttpMethod.PUT,
                new HttpEntity<>(body), Map.class, id).getBody();
    }

    @CircuitBreaker(name = "fip-agent", fallbackMethod = "deleteAgentFallback")
    @Retry(name = "fip-agent")
    public void deleteAgent(String id) {
        rest.delete("/api/v1/agents/{id}", id);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createAgentFallback(Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("createAgent", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> updateAgentFallback(String id, Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("updateAgent(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private void deleteAgentFallback(String id, Throwable t) {
        throw FipFallbacks.translate("deleteAgent(" + id + ")", t);
    }
}
