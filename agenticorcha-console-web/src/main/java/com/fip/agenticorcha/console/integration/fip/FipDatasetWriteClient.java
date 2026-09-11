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
public class FipDatasetWriteClient {

    private final RestTemplate rest;

    public FipDatasetWriteClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "createDatasetFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createDataset(Map<String, Object> body) {
        return rest.postForObject("/api/v1/datasets", body, Map.class);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "updateDatasetFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> updateDataset(String id, Map<String, Object> body) {
        return rest.exchange("/api/v1/datasets/{id}", HttpMethod.PUT,
                new HttpEntity<>(body), Map.class, id).getBody();
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "deleteDatasetFallback")
    @Retry(name = "fip-unified")
    public void deleteDataset(String id) {
        rest.delete("/api/v1/datasets/{id}", id);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createDatasetFallback(Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("createDataset", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> updateDatasetFallback(String id, Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("updateDataset(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private void deleteDatasetFallback(String id, Throwable t) {
        throw FipFallbacks.translate("deleteDataset(" + id + ")", t);
    }
}
