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
public class FipSessionClient {

    private static final Logger log = LoggerFactory.getLogger(FipSessionClient.class);

    private final RestTemplate rest;

    public FipSessionClient(@Qualifier("fipAgentRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-agent", fallbackMethod = "listSessionsFallback")
    @Retry(name = "fip-agent")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listSessions() {
        List<Map<String, Object>> body = rest.getForObject("/api/sessions", List.class);
        return body == null ? Collections.emptyList() : body;
    }

    @CircuitBreaker(name = "fip-agent", fallbackMethod = "getSessionDetailFallback")
    @Retry(name = "fip-agent")
    @SuppressWarnings("unchecked")
    public Map<String, Object> getSessionDetail(String sessionId) {
        Map<String, Object> body = rest.getForObject("/api/sessions/detail?sessionId={sid}", Map.class, sessionId);
        return body == null ? Collections.emptyMap() : body;
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listSessionsFallback(Throwable t) {
        log.warn("fip_agent_gateway unreachable via listSessions: {}", t.toString());
        throw new BizException(ErrorCode.FIP_UNREACHABLE, t.getMessage(), t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> getSessionDetailFallback(String sessionId, Throwable t) {
        log.warn("fip_agent_gateway unreachable via getSessionDetail({}): {}", sessionId, t.toString());
        throw new BizException(ErrorCode.FIP_UNREACHABLE, t.getMessage(), t);
    }
}
