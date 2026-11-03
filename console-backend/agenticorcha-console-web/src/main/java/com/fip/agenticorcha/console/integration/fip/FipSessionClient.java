package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * gateway {@code /api/v1/sessions} 的客户端。
 *
 * <p>gateway 侧已经是「DB 优先 + checkpointer 兜底」的合并列表,每条带
 * {@code dataSource} —— Console 这里原样透传,不做二次建模,
 * 演示会话的标记才不会在后端被抹掉。
 */
@Component
public class FipSessionClient {

    private final RestTemplate rest;

    public FipSessionClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listSessionsFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> listSessions(int page, int pageSize) {
        // paginated=true → {items,total,page,page_size}。带 total 是因为前端
        // 「总会话」要的是全量数字，不能拿当前页的条数冒充。
        Map<String, Object> body = rest.getForObject(
                "/api/v1/sessions?page={page}&page_size={pageSize}&paginated=true",
                Map.class, page, pageSize);
        if (body == null) {
            return Map.of("items", Collections.emptyList(), "total", 0);
        }
        Object items = body.get("items");
        if (!(items instanceof List<?>)) {
            return Map.of("items", Collections.emptyList(), "total", 0);
        }
        return body;
    }

    @SuppressWarnings("unused")
    private Map<String, Object> listSessionsFallback(int page, int pageSize, Throwable t) {
        throw FipFallbacks.translate("listSessions", t);
    }
}
