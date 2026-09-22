package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@Component
public class FipSkillClient {

    private final RestTemplate rest;

    public FipSkillClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listSkillsFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listSkills() {
        List<Map<String, Object>> body = rest.getForObject("/api/v1/skills", List.class);
        return body == null ? Collections.emptyList() : body;
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listSkillsFallback(Throwable t) {
        throw FipFallbacks.translate("listSkills", t);
    }
}
