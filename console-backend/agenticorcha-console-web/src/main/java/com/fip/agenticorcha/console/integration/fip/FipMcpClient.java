package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Phase P2-A.2 — wire Console MCP server registry to the unified gateway.
 *
 * <p>Replaces the {@code McpServerService} stub. The gateway exposes
 * {@code /api/v1/mcp/servers*} with the same CRUD + check semantics used by
 * {@link FipChannelClient}.
 */
@Component
public class FipMcpClient {

    private final RestTemplate rest;

    public FipMcpClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listMcpServersFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listMcpServers() {
        List<Map<String, Object>> body = rest.getForObject("/api/v1/mcp/servers", List.class);
        return body == null ? Collections.emptyList() : body;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "getMcpServerFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> getMcpServer(String id) {
        return rest.getForObject("/api/v1/mcp/servers/{id}", Map.class, id);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "createMcpServerFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createMcpServer(Map<String, Object> body) {
        return rest.postForObject("/api/v1/mcp/servers", body, Map.class);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "updateMcpServerFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> updateMcpServer(String id, Map<String, Object> body) {
        return rest.exchange("/api/v1/mcp/servers/{id}", HttpMethod.PUT,
                new HttpEntity<>(body), Map.class, id).getBody();
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "deleteMcpServerFallback")
    @Retry(name = "fip-unified")
    public void deleteMcpServer(String id) {
        rest.delete("/api/v1/mcp/servers/{id}", id);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "checkMcpServerFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> checkMcpServer(String id) {
        return rest.postForObject("/api/v1/mcp/servers/{id}/check", Map.of(), Map.class, id);
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listMcpServersFallback(Throwable t) {
        throw FipFallbacks.translate("listMcpServers", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> getMcpServerFallback(String id, Throwable t) {
        throw FipFallbacks.translate("getMcpServer(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createMcpServerFallback(Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("createMcpServer", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> updateMcpServerFallback(String id, Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("updateMcpServer(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private void deleteMcpServerFallback(String id, Throwable t) {
        throw FipFallbacks.translate("deleteMcpServer(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> checkMcpServerFallback(String id, Throwable t) {
        throw FipFallbacks.translate("checkMcpServer(" + id + ")", t);
    }
}
