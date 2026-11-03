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
 * gateway {@code /api/v1/resources} 的客户端 —— 资源表(kb / ds / metric)。
 *
 * <p>Console 自己的 {@code /api/v1/knowledge} 与 {@code /api/v1/datasets}
 * 也是这张表,但只暴露各自的视图;工具页要的是「全部资源」这一面。
 */
@Component
public class FipResourceClient {

    private final RestTemplate rest;

    public FipResourceClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listResourcesFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listResources(String type, int page, int pageSize) {
        List<Map<String, Object>> body = rest.getForObject(
                "/api/v1/resources?type={type}&page={page}&page_size={pageSize}",
                List.class, type, page, pageSize);
        return body == null ? Collections.emptyList() : body;
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listResourcesFallback(
            String type, int page, int pageSize, Throwable t) {
        throw FipFallbacks.translate("listResources", t);
    }
}
