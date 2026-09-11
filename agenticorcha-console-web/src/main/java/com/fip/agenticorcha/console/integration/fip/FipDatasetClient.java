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
public class FipDatasetClient {

    private final RestTemplate rest;

    public FipDatasetClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listDatasetsFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listDatasets() {
        List<Map<String, Object>> body = rest.getForObject("/api/v1/datasets", List.class);
        return body == null ? Collections.emptyList() : body;
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listDatasetsFallback(Throwable t) {
        throw FipFallbacks.translate("listDatasets", t);
    }
}
