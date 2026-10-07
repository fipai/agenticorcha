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
public class FipSkillClient {

    private final RestTemplate rest;

    public FipSkillClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listSkillsFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listSkills() {
        List<Map<String, Object>> body = rest.getForObject("/api/v1/skills", List.class);
        return body == null ? Collections.emptyList() : body;
    }

    /**
     * Phase P1-A — shared skill 完整版:拿到绑定这个 skill 的 agent 列表(多对多反向查询)。
     * 对应 gateway {@code GET /api/v1/skills/{skill_id}/bindings},返回每个
     * binding agent 的完整 serialize 输出(id / name / desc / ...),前端无需
     * 再调 {@code /api/v1/agents} 做交叉引用。
     */
    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listSkillBindingsFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listSkillBindings(String skillId) {
        List<Map<String, Object>> body = rest.getForObject(
                "/api/v1/skills/{id}/bindings", List.class, skillId);
        return body == null ? Collections.emptyList() : body;
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listSkillsFallback(Throwable t) {
        throw FipFallbacks.translate("listSkills", t);
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listSkillBindingsFallback(String skillId, Throwable t) {
        throw FipFallbacks.translate("listSkillBindings(" + skillId + ")", t);
    }
}
