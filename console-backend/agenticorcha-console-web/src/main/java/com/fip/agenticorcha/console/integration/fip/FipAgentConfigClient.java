package com.fip.agenticorcha.console.integration.fip;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/** Proxy for the Agent draft/publish configuration surface on unified gateway. */
@Component
public class FipAgentConfigClient {

    private final RestTemplate rest;

    public FipAgentConfigClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> get(String agentId) {
        return rest.getForObject("/api/v1/agents/{id}/config", Map.class, agentId);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> update(String agentId, Map<String, Object> body) {
        return rest.exchange(
                "/api/v1/agents/{id}/config",
                HttpMethod.PUT,
                new HttpEntity<>(body),
                Map.class,
                agentId
        ).getBody();
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> publish(String agentId) {
        return rest.postForObject("/api/v1/agents/{id}/publish", null, Map.class, agentId);
    }
}
