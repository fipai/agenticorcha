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
 * gateway {@code /api/v1/notifications} 的客户端。
 *
 * <p>通知行原样透传（含 {@code dataSource}）—— 演示通知不能混进真实未读数。
 */
@Component
public class FipNotificationClient {

    private final RestTemplate rest;

    public FipNotificationClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listNotificationsFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listNotifications(int page, int pageSize) {
        List<Map<String, Object>> body = rest.getForObject(
                "/api/v1/notifications?page={page}&page_size={pageSize}",
                List.class, page, pageSize);
        return body == null ? Collections.emptyList() : body;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "markReadFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> markRead(String id) {
        return rest.exchange("/api/v1/notifications/{id}/read", HttpMethod.POST,
                new HttpEntity<>(Map.of()), Map.class, id).getBody();
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "markAllReadFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> markAllRead() {
        return rest.exchange("/api/v1/notifications/read-all", HttpMethod.POST,
                new HttpEntity<>(Map.of()), Map.class).getBody();
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listNotificationsFallback(int page, int pageSize, Throwable t) {
        throw FipFallbacks.translate("listNotifications", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> markReadFallback(String id, Throwable t) {
        throw FipFallbacks.translate("markNotificationRead(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> markAllReadFallback(Throwable t) {
        throw FipFallbacks.translate("markAllNotificationsRead", t);
    }
}
