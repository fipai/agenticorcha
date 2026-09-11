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
 * Admin proxy endpoints bridged through the unified gateway to the
 * Agent Gateway ({@code :8081}). Unified forwards
 * {@code /api/admin/reload-config}, {@code /api/admin/drain/*}.
 *
 * <p>The unified side re-checks {@code X-Internal-Token}; the Agent side
 * accepts the body and (for drain) an internal Bearer token injected by
 * unified — Console clients never speak Agent directly.
 */
@Component
public class FipAdminClient {

    private final RestTemplate rest;

    public FipAdminClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "reloadConfigFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> reloadConfig() {
        return rest.postForObject("/api/admin/reload-config", null, Map.class);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "drainStartFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> drainStart() {
        return rest.exchange("/api/admin/drain/start", HttpMethod.POST,
                HttpEntity.EMPTY, Map.class).getBody();
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "drainStopFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> drainStop() {
        return rest.exchange("/api/admin/drain/stop", HttpMethod.POST,
                HttpEntity.EMPTY, Map.class).getBody();
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "drainStatusFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> drainStatus() {
        return rest.getForObject("/api/admin/drain/status", Map.class);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> reloadConfigFallback(Throwable t) {
        throw FipFallbacks.translate("reloadConfig", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> drainStartFallback(Throwable t) {
        throw FipFallbacks.translate("drainStart", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> drainStopFallback(Throwable t) {
        throw FipFallbacks.translate("drainStop", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> drainStatusFallback(Throwable t) {
        throw FipFallbacks.translate("drainStatus", t);
    }
}
