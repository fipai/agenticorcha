package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * gateway {@code /api/v1/search} 的客户端 —— 跨智能体 / 技能 / 资源 / 任务的关键词搜索。
 */
@Component
public class FipSearchClient {

    private final RestTemplate rest;

    public FipSearchClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "searchFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> search(String q, String kind, int limit) {
        Map<String, Object> body = rest.getForObject(
                "/api/v1/search?q={q}&kind={kind}&limit={limit}",
                Map.class, q, kind, limit);
        if (body == null) {
            return Map.of("query", q, "items", Collections.emptyList(), "total", 0);
        }
        Object items = body.get("items");
        if (!(items instanceof List<?>)) {
            return Map.of("query", q, "items", Collections.emptyList(), "total", 0);
        }
        return body;
    }

    @SuppressWarnings("unused")
    private Map<String, Object> searchFallback(String q, String kind, int limit, Throwable t) {
        throw FipFallbacks.translate("search", t);
    }
}
