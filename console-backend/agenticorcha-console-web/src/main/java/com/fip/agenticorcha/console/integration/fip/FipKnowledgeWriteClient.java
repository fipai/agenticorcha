package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

@Component
public class FipKnowledgeWriteClient {

    private final RestTemplate rest;

    public FipKnowledgeWriteClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "createKnowledgeFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createKnowledge(Map<String, Object> body) {
        return rest.postForObject("/api/v1/knowledge", body, Map.class);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "deleteKnowledgeFallback")
    @Retry(name = "fip-unified")
    public void deleteKnowledge(String id) {
        rest.delete("/api/v1/knowledge/{id}", id);
    }

    /**
     * Phase 5c — dedicated index-config update. Forwards to fip's
     * {@code PUT /api/v1/knowledge/{id}/index-config} so the structured
     * {@code index_config} is persisted in a typed slot (fip side stores it
     * in {@code meta} with a {@code [index]} marker line until the ORM
     * gains a real column).
     */
    @CircuitBreaker(name = "fip-unified", fallbackMethod = "updateIndexConfigFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> updateIndexConfig(String id, Map<String, Object> body) {
        return rest.exchange("/api/v1/knowledge/{id}/index-config", HttpMethod.PUT,
                new HttpEntity<>(body), Map.class, id).getBody();
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createKnowledgeFallback(Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("createKnowledge", t);
    }

    @SuppressWarnings("unused")
    private void deleteKnowledgeFallback(String id, Throwable t) {
        throw FipFallbacks.translate("deleteKnowledge(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> updateIndexConfigFallback(String id, Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("updateIndexConfig(" + id + ")", t);
    }
}
