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

/**
 * Phase 4 — fip proxy for {@code /api/v1/knowledge}.
 *
 * <p>fip has not yet exposed this endpoint (PHASE4-PLAN §9 risk register),
 * so {@link #listKnowledge()} will surface as FIP_UNREACHABLE and the service
 * layer falls back to an empty page.
 */
@Component
public class FipKnowledgeClient {

    private static final Logger log = LoggerFactory.getLogger(FipKnowledgeClient.class);

    private final RestTemplate rest;

    public FipKnowledgeClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listKnowledgeFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listKnowledge() {
        List<Map<String, Object>> body = rest.getForObject("/api/v1/knowledge", List.class);
        return body == null ? Collections.emptyList() : body;
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listKnowledgeFallback(Throwable t) {
        log.warn("fip_unified_gateway unreachable via listKnowledge: {}", t.toString());
        throw new BizException(ErrorCode.FIP_UNREACHABLE, t.getMessage(), t);
    }
}