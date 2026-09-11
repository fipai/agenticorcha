package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

/**
 * Write surface for fip's {@code LlmConfig} via the unified gateway
 * ({@code GET/POST/PUT/DELETE /api/v1/models}).
 *
 * <p>The model primary key is a string {@code model_id} (not a numeric id
 * like the other entities), so all path params use that.
 */
@Component
public class FipModelWriteClient {

    private final RestTemplate rest;

    public FipModelWriteClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listModelsFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listModels() {
        List<Map<String, Object>> body = rest.getForObject("/api/v1/models", List.class);
        return body == null ? List.of() : body;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "createModelFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createModel(Map<String, Object> body) {
        return rest.postForObject("/api/v1/models", body, Map.class);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "updateModelFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> updateModel(String modelId, Map<String, Object> body) {
        return rest.exchange("/api/v1/models/{model_id}", HttpMethod.PUT,
                new HttpEntity<>(body), Map.class, modelId).getBody();
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "deleteModelFallback")
    @Retry(name = "fip-unified")
    public void deleteModel(String modelId) {
        rest.delete("/api/v1/models/{model_id}", modelId);
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listModelsFallback(Throwable t) {
        throw FipFallbacks.translate("listModels", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createModelFallback(Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("createModel", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> updateModelFallback(String modelId, Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("updateModel(" + modelId + ")", t);
    }

    @SuppressWarnings("unused")
    private void deleteModelFallback(String modelId, Throwable t) {
        throw FipFallbacks.translate("deleteModel(" + modelId + ")", t);
    }
}
