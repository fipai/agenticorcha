package com.fip.agenticorcha.console.api.v1.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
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

    @Test
    void overviewReturnsCardsAndRecentAgents() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/agents"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("[{\"agent_id\":\"a1\",\"name\":\"alpha\",\"owner_type\":2},"
                        + "{\"agent_id\":\"a2\",\"name\":\"beta\",\"owner_type\":1},"
                        + "{\"agent_id\":\"a3\",\"name\":\"gamma\",\"owner_type\":2}]")));

        MvcResult result = mvc.perform(get("/api/v1/dashboard/overview"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("agentTotal").asLong()).isEqualTo(3);
        assertThat(body.get("todayInvocations").asLong()).isEqualTo(30);
        assertThat(body.get("errorCount24h").asLong()).isEqualTo(0);
        assertThat(body.get("tokenUsage7d")).hasSize(7);
        // 7 entries, each {date, tokens:0}
        for (JsonNode day : body.get("tokenUsage7d")) {
            assertThat(day.get("tokens").asLong()).isEqualTo(0);
            assertThat(day.get("date").asText()).isNotEmpty();
        }
        assertThat(body.get("recentAgents")).hasSize(3);
        assertThat(body.get("recentAgents").get(0).get("id").asText()).isEqualTo("a1");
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
        assertThat(body.get("tokenUsage7d")).hasSize(7);
    }
}