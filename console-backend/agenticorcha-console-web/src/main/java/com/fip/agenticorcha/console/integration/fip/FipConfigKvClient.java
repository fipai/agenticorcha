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
 * gateway {@code /api/v1/config/kv} 的客户端 —— 平台级 KV 配置。
 *
 * <p>读接口匿名可读;PUT / DELETE 需要 {@code X-Internal-Token},
 * 由 {@link InternalTokenInterceptor} 自动注入 —— 这也是配置中心必须走
 * Console 后端代理、不能由 SPA 直连 gateway 的原因。
 */
@Component
public class FipConfigKvClient {

    private final RestTemplate rest;

    public FipConfigKvClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> list(String category, String keyword) {
        StringBuilder url = new StringBuilder("/api/v1/config/kv");
        boolean first = true;
        if (category != null && !category.isBlank()) {
            url.append(first ? "?" : "&").append("category=").append(category);
            first = false;
        }
        if (keyword != null && !keyword.isBlank()) {
            url.append(first ? "?" : "&").append("keyword=").append(keyword);
        }
        Map<String, Object> body = rest.getForObject(url.toString(), Map.class);
        return body == null ? Map.of("items", Collections.emptyList(), "total", 0) : body;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "getFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> get(String key) {
        Map<String, Object> body = rest.getForObject(
                "/api/v1/config/kv/{key}", Map.class, key);
        return body == null ? Map.of() : body;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "upsertFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> upsert(String key, Map<String, Object> body) {
        Map<String, Object> resp = rest.exchange(
                "/api/v1/config/kv/{key}",
                HttpMethod.PUT,
                new HttpEntity<>(body),
                Map.class,
                key
        ).getBody();
        return resp == null ? Map.of() : resp;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "deleteFallback")
    @Retry(name = "fip-unified")
    public void delete(String key) {
        rest.delete("/api/v1/config/kv/{key}", key);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> listFallback(String category, String keyword, Throwable t) {
        throw FipFallbacks.translate("listConfigKv", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> getFallback(String key, Throwable t) {
        throw FipFallbacks.translate("getConfigKv", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> upsertFallback(String key, Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("upsertConfigKv", t);
    }

    @SuppressWarnings("unused")
    private void deleteFallback(String key, Throwable t) {
        throw FipFallbacks.translate("deleteConfigKv", t);
    }
}
