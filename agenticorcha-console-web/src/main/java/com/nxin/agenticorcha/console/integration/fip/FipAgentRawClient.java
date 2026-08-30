package com.nxin.agenticorcha.console.integration.fip;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.Map;

/**
 * Raw fip agent client — same wire contract as {@link FipAgentClient} but
 * <strong>without</strong> Resilience4j {@code @CircuitBreaker} / {@code @Retry}
 * annotations.
 *
 * <p>Phase 3 §4 fix for Phase 2 deviation §5.1: when fip returns an HTTP 404
 * for {@code /api/agents/{id}}, the circuit breaker fallback used to fire
 * <em>before</em> the service-layer try-catch, masking the 404 as 502. By
 * routing single-agent fetches through this raw client, the
 * {@code HttpClientErrorException.NotFound} propagates to the service layer
 * where {@code BizException(RESOURCE_NOT_FOUND)} is raised and surfaces a
 * clean 404 on the wire.
 *
 * <p>List endpoints still go through {@link FipAgentClient} (which keeps
 * its breaker) so empty-page graceful degradation is preserved.
 */
@Component
public class FipAgentRawClient {

    private final RestTemplate rest;

    public FipAgentRawClient(@Qualifier("fipAgentRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    /**
     * Fetch a single agent by id. Returns an empty map if the body is null;
     * HTTP 4xx (e.g., 404) propagates as {@code HttpClientErrorException} so
     * the service layer can convert it to the appropriate business error.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getAgent(String agentId) {
        Map<String, Object> body = rest.getForObject("/api/agents/{id}", Map.class, agentId);
        return body == null ? Collections.emptyMap() : body;
    }
}
