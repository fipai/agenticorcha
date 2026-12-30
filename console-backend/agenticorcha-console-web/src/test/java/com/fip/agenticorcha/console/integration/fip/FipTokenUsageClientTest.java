package com.fip.agenticorcha.console.integration.fip;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpMethod.POST;

/**
 * 用量上报客户端的契约。
 *
 * <p>钉三件事：
 * <ol>
 *   <li>上报的是 direct-llm 那份 {@code {模型名: 总 token 数}}，原样交给网关；</li>
 *   <li><b>不带 prompt/completion 拆分</b> —— 拿不到就不报，网关据此留 NULL，
 *       Token 页显示「未接入」；报 0 会被渲染成「没消耗 prompt token」这种不存在的结论；</li>
 *   <li>网关挂了只吞掉异常 —— 计量失败不该让任务失败。</li>
 * </ol>
 */
class FipTokenUsageClientTest {

    private RestTemplate rest;
    private MockRestServiceServer server;
    private FipTokenUsageClient client;

    @BeforeEach
    void setUp() {
        rest = new RestTemplate();
        server = MockRestServiceServer.bindTo(rest).build();
        client = new FipTokenUsageClient(rest);
    }

    @Test
    void reportsTokenTotalWithoutInventingSplits() {
        server.expect(requestTo("/api/v1/internal/token_usage"))
                .andExpect(method(POST))
                .andExpect(jsonPath("$.conversation_id").value("conv-1"))
                .andExpect(jsonPath("$.tenant_id").value("tenant-1"))
                .andExpect(jsonPath("$.agent_name").value("sales-agent"))
                .andExpect(jsonPath("$.token_total.deepseek-chat").value(268))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("prompt_tokens"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("completion_tokens"))))
                .andRespond(withSuccess("{\"id\":1,\"ok\":true}", MediaType.APPLICATION_JSON));

        client.report("conv-1", "tenant-1", "sales-agent", Map.of("deepseek-chat", 268));

        server.verify();
    }

    @Test
    void emptyTokenTotalReportsNothing() {
        // 没有登记任何期望 —— 一旦真的发出请求，MockRestServiceServer 会因「多余的请求」抛
        // AssertionError（它不是 Exception，客户端吞不掉）。没有数量就没有「消耗」这一事实。
        client.report("conv-1", "tenant-1", "sales-agent", Map.of());

        server.verify();
    }

    @Test
    void gatewayFailureIsSwallowed() {
        server.expect(requestTo("/api/v1/internal/token_usage"))
                .andRespond(withServerError());

        client.report("conv-1", "tenant-1", "sales-agent", Map.of("deepseek-chat", 268));

        server.verify();
    }
}
