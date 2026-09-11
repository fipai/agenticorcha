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
public class FipSkillWriteClient {

    private final RestTemplate rest;

    public FipSkillWriteClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "createSkillFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createSkill(Map<String, Object> body) {
        return rest.postForObject("/api/v1/skills", body, Map.class);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "updateSkillFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> updateSkill(String id, Map<String, Object> body) {
        return rest.exchange("/api/v1/skills/{id}", HttpMethod.PUT,
                new HttpEntity<>(body), Map.class, id).getBody();
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "deleteSkillFallback")
    @Retry(name = "fip-unified")
    public void deleteSkill(String id) {
        rest.delete("/api/v1/skills/{id}", id);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createSkillFallback(Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("createSkill", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> updateSkillFallback(String id, Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("updateSkill(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private void deleteSkillFallback(String id, Throwable t) {
        throw FipFallbacks.translate("deleteSkill(" + id + ")", t);
    }
}
