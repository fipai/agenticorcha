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
public class FipAgentClient {

    private final RestTemplate rest;

    public FipAgentClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listAgentsFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listAgents() {
        List<Map<String, Object>> body = rest.getForObject("/api/v1/agents", List.class);
        return body == null ? Collections.emptyList() : body;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "getAgentFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> getAgent(String agentId) {
        Map<String, Object> body = rest.getForObject("/api/v1/agents/{id}", Map.class, agentId);
        return body == null ? Collections.emptyMap() : body;
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listAgentsFallback(Throwable t) {
        throw FipFallbacks.translate("listAgents", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> getAgentFallback(String agentId, Throwable t) {
        throw FipFallbacks.translate("getAgent(" + agentId + ")", t);
    }
}
