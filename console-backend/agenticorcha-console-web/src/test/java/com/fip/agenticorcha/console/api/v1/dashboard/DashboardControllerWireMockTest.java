package com.fip.agenticorcha.console.api.v1.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.ZoneOffset;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = ApiV1ControllerTestApp.class,
        properties = {
                "spring.http.client.factory=jdk",
                "spring.autoconfigure.exclude=" +
                        "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration," +
                        "org.springframework.boot.actuate.autoconfigure.security.servlet.ManagementWebSecurityAutoConfiguration," +
                        "org.jasig.cas.client.boot.autoconfigure.CasAutoConfiguration",
                "agenticorcha.fip.api-token=test-internal-token",
                "agenticorcha.fip.connect-timeout-ms=1000",
                "agenticorcha.fip.read-timeout-ms=1000",
                "agenticorcha.auth.mock.enabled=true",
                "agenticorcha.auth.mock.default-user=alice",
                "agenticorcha.auth.mode=MOCK",
                "resilience4j.retry.instances.fip-agent.maxAttempts=1",
                "resilience4j.retry.instances.fip-agent.waitDuration=10ms"
        })
@Import(com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport.class)
@AutoConfigureMockMvc
class DashboardControllerWireMockTest {

    private static WireMockServer wireMock;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private TaskRunRepository taskRunRepository;

    @DynamicPropertySource
    static void overrideFipBaseUrl(DynamicPropertyRegistry registry) {
        wireMock = new WireMockServer(0);
        wireMock.start();
        registry.add("agenticorcha.fip.agent-base-url", () -> "http://localhost:" + wireMock.port());
        registry.add("agenticorcha.fip.unified-base-url", () -> "http://localhost:" + wireMock.port());
        registry.add("agenticorcha.fip.directllm-base-url", () -> "http://localhost:" + wireMock.port());
    }

    @BeforeEach
    void resetStubs() {
        wireMock.resetAll();
        assertThat(authModeResolver.currentMode().name()).isEqualTo("MOCK");
    }

    /**
     * 「今日调用」必须来自 {@code task_runs} 的真实计数 ——
     * 早先的实现是 {@code recentAgents.size() * 10}，那是编造的数字。
     */
    @Test
    void overviewCountsInvocationsFromTaskRuns() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/agents"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("[{\"agent_id\":\"a1\",\"name\":\"alpha\",\"owner_type\":2},"
                        + "{\"agent_id\":\"a2\",\"name\":\"beta\",\"owner_type\":1},"
                        + "{\"agent_id\":\"a3\",\"name\":\"gamma\",\"owner_type\":2}]")));

        when(taskRunRepository.countByTenantIdAndCreatedAtGreaterThanEqual(anyString(), any()))
                .thenReturn(7L);
        when(taskRunRepository.countFailuresSince(anyString(), any())).thenReturn(2L);

        MvcResult result = mvc.perform(get("/api/v1/dashboard/overview"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("agentTotal").asLong()).isEqualTo(3);
        assertThat(body.get("todayInvocations").asLong()).isEqualTo(7L);
        assertThat(body.get("errorCount24h").asLong()).isEqualTo(2L);
        assertThat(body.get("recentAgents")).hasSize(3);
        assertThat(body.get("recentAgents").get(0).get("id").asText()).isEqualTo("a1");
    }

    /**
     * gateway 的 token 聚合可用时 —— 7 个 UTC 自然日，每天一个数。
     */
    @Test
    void overviewTokenUsageIsSevenUtcDaysFromGateway() throws Exception {
        // 时间戳必须相对「今天」算：DashboardService 的窗口是 today.minusDays(i)，
        // index 6 = 今天。写死日期的版本在写完的第 2 天就开始红（提交于 2026-11-03，
        // 断言的是 11-02/11-03，到 11-04 就整体错位 —— 一个没人注意的日期炸弹）。
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String dayMinus1 = today.minusDays(1).toString();
        String day0 = today.toString();

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/agents"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json").withBody("[]")));
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                        urlEqualTo("/api/v1/dashboard/token?days=7&bucket_days=1"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"totalTokens\":120,\"timeseries\":[{\"timestamp\":\"" + dayMinus1
                                + "T00:00:00+00:00\",\"tokens\":40},"
                                + "{\"timestamp\":\"" + day0 + "T00:00:00+00:00\",\"tokens\":80}]}")));

        MvcResult result = mvc.perform(get("/api/v1/dashboard/overview"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("tokenUsage7d")).hasSize(7);
        assertThat(body.get("dataSource").asText()).isEqualTo("REAL");

        JsonNode last = body.get("tokenUsage7d").get(6);
        assertThat(last.get("tokens").asLong()).isEqualTo(80L);
        JsonNode sixth = body.get("tokenUsage7d").get(5);
        assertThat(sixth.get("tokens").asLong()).isEqualTo(40L);
        // 没有任何上报的那天 —— null，不是 0
        assertThat(body.get("tokenUsage7d").get(0).get("tokens").isNull()).isTrue();
    }

    /**
     * gateway token 聚合挂掉 —— 整块降级成 UNAVAILABLE，不抛 502。
     */
    @Test
    void overviewDegradesWhenGatewayTokenUnavailable() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/agents"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json").withBody("[]")));
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                        urlEqualTo("/api/v1/dashboard/token?days=7&bucket_days=1"))
                .willReturn(aResponse().withStatus(500)));

        MvcResult result = mvc.perform(get("/api/v1/dashboard/overview"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("dataSource").asText()).isEqualTo("UNAVAILABLE");
        assertThat(body.get("tokenUsage7d")).isEmpty();
    }

    @Test
    void overviewReturnsZeroAgentsWhenFipReturnsEmpty() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/agents"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("[]")));

        MvcResult result = mvc.perform(get("/api/v1/dashboard/overview"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("agentTotal").asLong()).isEqualTo(0);
        assertThat(body.get("recentAgents")).isEmpty();
    }
}