package com.fip.agenticorcha.console.integration.fip;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 把一次 direct-llm 调用的 token 用量上报给 unified gateway（写 {@code token_usage}）。
 *
 * <p><b>为什么要有这一条</b>：Console 的任务中心自己调 direct-llm（见
 * {@link DirectLlmChatClient}），不经过 agent gateway，所以这条路上的消耗从来没进过
 * {@code token_usage} —— DashboardToken 上的总量比实际少算了任务中心这一块。
 *
 * <p><b>只报拿得到的</b>：direct-llm 的 end 帧只给 {@code {模型名: 总 token 数}}，
 * prompt/completion 拆分没有就不报（网关侧留 NULL，显示成「未接入」而不是 0）；
 * provider 也拿不到，网关按模型名前缀推。
 *
 * <p><b>不报 user_id</b>：Console 的执行人 id 与 gateway 那边的 {@code users} 表不是同一套，
 * 报过去会撞外键、整行落不下来。拿不到就留空 —— 没有依据的键比空键更糟。
 *
 * <p><b>失败只 log</b>：计量失败不该让任务失败，用量没记上比任务跑不成轻得多。
 */
@Slf4j
@Component
public class FipTokenUsageClient {

    private final RestTemplate rest;

    public FipTokenUsageClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    /**
     * 上报一次调用的用量。
     *
     * @param tokenTotal direct-llm 的 {@code token_total}，形如 {@code {"deepseek-chat": 268}}；
     *                   为空表示没有数量可报，直接返回 —— 没有数量就没有「消耗」这一事实
     */
    public void report(String conversationId, String tenantId, String agentName,
                       Map<String, Object> tokenTotal) {
        if (tokenTotal == null || tokenTotal.isEmpty()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("conversation_id", conversationId);
        body.put("tenant_id", tenantId);
        body.put("agent_name", agentName);
        body.put("token_total", tokenTotal);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        try {
            rest.postForObject("/api/v1/internal/token_usage", new HttpEntity<>(body, headers), Map.class);
        } catch (Exception e) {
            log.warn("token_usage 上报失败（不影响任务结果）: conv={} agent={} err={}",
                    conversationId, agentName, e.toString());
        }
    }
}
