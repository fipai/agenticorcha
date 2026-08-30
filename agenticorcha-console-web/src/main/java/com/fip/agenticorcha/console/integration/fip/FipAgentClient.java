package com.nxin.agenticorcha.console.integration.fip;

import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@Component
public class FipAgentClient {

    private static final Logger log = LoggerFactory.getLogger(FipAgentClient.class);

    private final RestTemplate rest;

    public FipAgentClient(@Qualifier("fipAgentRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-agent", fallbackMethod = "listAgentsFallback")
    @Retry(name = "fip-agent")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listAgents() {
        List<Map<String, Object>> body = rest.getForObject("/api/agents", List.class);
        return body == null ? Collections.emptyList() : body;
    }

    /**
     * Phase 2: fetch a single agent by id from fip. Returns an empty map if
     * the body is null (callers should treat that as 404 via the controller).
     */
    @CircuitBreaker(name = "fip-agent", fallbackMethod = "getAgentFallback")
    @Retry(name = "fip-agent")
    @SuppressWarnings("unchecked")
    public Map<String, Object> getAgent(String agentId) {
        Map<String, Object> body = rest.getForObject("/api/agents/{id}", Map.class, agentId);
        return body == null ? Collections.emptyMap() : body;
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listAgentsFallback(Throwable t) {
        log.warn("fip_agent_gateway unreachable via listAgents: {}", t.toString());
        throw new BizException(ErrorCode.FIP_UNREACHABLE, t.getMessage(), t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> getAgentFallback(String agentId, Throwable t) {
        log.warn("fip_agent_gateway unreachable via getAgent({}): {}", agentId, t.toString());
        throw new BizException(ErrorCode.FIP_UNREACHABLE, t.getMessage(), t);
    }
}
