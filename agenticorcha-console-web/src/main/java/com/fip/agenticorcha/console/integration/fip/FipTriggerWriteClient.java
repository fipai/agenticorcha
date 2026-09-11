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
public class FipTriggerWriteClient {

    private final RestTemplate rest;

    public FipTriggerWriteClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "createTriggerFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createTrigger(Map<String, Object> body) {
        return rest.postForObject("/api/v1/triggers", body, Map.class);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "updateTriggerFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> updateTrigger(String id, Map<String, Object> body) {
        return rest.exchange("/api/v1/triggers/{id}", HttpMethod.PUT,
                new HttpEntity<>(body), Map.class, id).getBody();
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "deleteTriggerFallback")
    @Retry(name = "fip-unified")
    public void deleteTrigger(String id) {
        rest.delete("/api/v1/triggers/{id}", id);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createTriggerFallback(Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("createTrigger", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> updateTriggerFallback(String id, Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("updateTrigger(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private void deleteTriggerFallback(String id, Throwable t) {
        throw FipFallbacks.translate("deleteTrigger(" + id + ")", t);
    }
}
