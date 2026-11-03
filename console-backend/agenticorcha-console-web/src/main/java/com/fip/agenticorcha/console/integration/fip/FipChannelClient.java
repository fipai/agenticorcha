package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

/**
 * Phase P2-A.2 — wire Console channel management to the unified gateway.
 *
 * <p>Replaces the {@code ChannelService} stub that returned empty pages and
 * threw {@code RESOURCE_NOT_FOUND} on detail. The gateway owns the channel
 * registry (vendor / endpoint / api key / rate-limit / enabled flag).
 */
@Component
public class FipChannelClient {

    private final RestTemplate rest;

    public FipChannelClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listChannelsFallback")
    @Retry(name = "fip-unified")
    public List<Map<String, Object>> listChannels() {
        // gateway 返回分页对象 {"items":[...],"total":n}，不是裸数组 —— 按数组反序列化会抛
        // Jackson 错，落进 fallback 变成 502，页面显示「加载失败」。
        Object body = rest.getForObject("/api/v1/channels", Object.class);
        return FipPayload.asItems(body);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "getChannelFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> getChannel(String id) {
        return rest.getForObject("/api/v1/channels/{id}", Map.class, id);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "createChannelFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createChannel(Map<String, Object> body) {
        return rest.postForObject("/api/v1/channels", body, Map.class);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "updateChannelFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> updateChannel(String id, Map<String, Object> body) {
        return rest.exchange("/api/v1/channels/{id}", HttpMethod.PUT,
                new HttpEntity<>(body), Map.class, id).getBody();
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "deleteChannelFallback")
    @Retry(name = "fip-unified")
    public void deleteChannel(String id) {
        rest.delete("/api/v1/channels/{id}", id);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "checkChannelFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> checkChannel(String id) {
        return rest.postForObject("/api/v1/channels/{id}/check", Map.of(), Map.class, id);
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listChannelsFallback(Throwable t) {
        throw FipFallbacks.translate("listChannels", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> getChannelFallback(String id, Throwable t) {
        throw FipFallbacks.translate("getChannel(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createChannelFallback(Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("createChannel", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> updateChannelFallback(String id, Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("updateChannel(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private void deleteChannelFallback(String id, Throwable t) {
        throw FipFallbacks.translate("deleteChannel(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> checkChannelFallback(String id, Throwable t) {
        throw FipFallbacks.translate("checkChannel(" + id + ")", t);
    }
}
