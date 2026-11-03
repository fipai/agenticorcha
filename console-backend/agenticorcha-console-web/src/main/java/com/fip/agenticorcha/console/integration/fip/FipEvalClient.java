package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.Map;

/**
 * gateway {@code /api/v1/eval/runs} 的客户端。
 *
 * <p>读接口匿名可读;写接口需要 {@code X-Internal-Token},
 * 由 {@link InternalTokenInterceptor} 自动注入。
 */
@Component
public class FipEvalClient {

    private final RestTemplate rest;

    public FipEvalClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listEvalRunsFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> listEvalRuns(int limit) {
        Map<String, Object> body = rest.getForObject(
                "/api/v1/eval/runs?limit={limit}", Map.class, limit);
        return body == null ? Map.of("items", Collections.emptyList(), "total", 0) : body;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "createEvalRunFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createEvalRun(Map<String, Object> payload) {
        Map<String, Object> body = rest.exchange(
                "/api/v1/eval/runs",
                HttpMethod.POST,
                new HttpEntity<>(payload),
                Map.class
        ).getBody();
        return body == null ? Map.of() : body;
    }

    @SuppressWarnings("unused")
    private Map<String, Object> listEvalRunsFallback(int limit, Throwable t) {
        throw FipFallbacks.translate("listEvalRuns", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createEvalRunFallback(Map<String, Object> payload, Throwable t) {
        throw FipFallbacks.translate("createEvalRun", t);
    }
}
