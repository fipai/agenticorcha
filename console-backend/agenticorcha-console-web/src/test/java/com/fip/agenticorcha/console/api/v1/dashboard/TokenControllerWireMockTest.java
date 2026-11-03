package com.fip.agenticorcha.console.api.v1.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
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
@AutoConfigureMockMvc
@Import(Phase4BuilderTestSupport.class)
class TokenControllerWireMockTest {

    private static WireMockServer wireMock;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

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
     * token 用量来自 gateway 的 {@code token_usage} 聚合 ——
     * 早先的实现按序号编造 {@code 1000*(i+1)}，那不是任何真实消耗。
     */
    @Test
    void tokenUsageComesFromGatewayAggregate() throws Exception {
        wireMock.stubFor(WireMock.get(urlEqualTo("/api/v1/dashboard/token?days=30&bucket_days=1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"totalTokens\":1500,\"promptTokens\":900,\"completionTokens\":600,"
                                + "\"byAgent\":{\"alpha\":1500},\"byVendor\":{\"openai\":1500},"
                                + "\"timeseries\":[{\"timestamp\":\"2026-11-02T00:00:00Z\",\"tokens\":600},"
                                + "{\"timestamp\":\"2026-11-03T00:00:00Z\",\"tokens\":900}]}")));

        MvcResult result = mvc.perform(get("/api/v1/dashboard/token"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("totalTokens").asLong()).isEqualTo(1500L);
        assertThat(body.get("promptTokens").asLong()).isEqualTo(900L);
        assertThat(body.get("completionTokens").asLong()).isEqualTo(600L);
        assertThat(body.get("byAgent").get("alpha").asLong()).isEqualTo(1500L);
        assertThat(body.get("byVendor").get("openai").asLong()).isEqualTo(1500L);
        assertThat(body.get("timeseries")).hasSize(2);
        assertThat(body.get("dataSource").asText()).isEqualTo("REAL");
    }

    /**
     * 上游可用但库里没有上报记录 —— 真实的 0，不是「未接入」。
     */
    @Test
    void tokenUsageReportsRealZeroWhenNoRowsUploaded() throws Exception {
        wireMock.stubFor(WireMock.get(urlEqualTo("/api/v1/dashboard/token?days=30&bucket_days=1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"totalTokens\":0,\"promptTokens\":0,\"completionTokens\":0,"
                                + "\"byAgent\":{},\"byVendor\":{},\"timeseries\":[]}")));

        MvcResult result = mvc.perform(get("/api/v1/dashboard/token"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("totalTokens").asLong()).isZero();
        assertThat(body.get("byAgent")).isEmpty();
        assertThat(body.get("dataSource").asText()).isEqualTo("REAL");
    }

    /**
     * gateway 挂掉 —— 全部字段 null + UNAVAILABLE，不抛 502。
     */
    @Test
    void tokenUsageDegradesWhenGatewayUnavailable() throws Exception {
        wireMock.stubFor(WireMock.get(urlEqualTo("/api/v1/dashboard/token?days=30&bucket_days=1"))
                .willReturn(aResponse().withStatus(500)));

        MvcResult result = mvc.perform(get("/api/v1/dashboard/token"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("totalTokens").isNull()).isTrue();
        assertThat(body.get("promptTokens").isNull()).isTrue();
        assertThat(body.get("timeseries")).isEmpty();
        assertThat(body.get("dataSource").asText()).isEqualTo("UNAVAILABLE");
    }
}