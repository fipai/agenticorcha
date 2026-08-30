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
 * Phase 4 — fip proxy for {@code /api/v1/triggers}.
 *
 * <p>fip has not yet exposed this endpoint (PHASE4-PLAN §9 risk register),
 * so {@link #listTriggers()} will surface as FIP_UNREACHABLE and the service
 * layer falls back to an empty page.
 */
@Component
public class FipTriggerClient {

    private static final Logger log = LoggerFactory.getLogger(FipTriggerClient.class);

    private final RestTemplate rest;

    public FipTriggerClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listTriggersFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listTriggers() {
        List<Map<String, Object>> body = rest.getForObject("/api/v1/triggers", List.class);
        return body == null ? Collections.emptyList() : body;
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listTriggersFallback(Throwable t) {
        log.warn("fip_unified_gateway unreachable via listTriggers: {}", t.toString());
        throw new BizException(ErrorCode.FIP_UNREACHABLE, t.getMessage(), t);
    }
}