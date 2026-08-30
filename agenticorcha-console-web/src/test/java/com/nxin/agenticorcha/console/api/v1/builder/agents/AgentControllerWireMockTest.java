package com.nxin.agenticorcha.console.api.v1.builder.agents;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.nxin.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.nxin.agenticorcha.console.common.auth.AuthModeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WireMock-backed integration test for {@link AgentController}.
 *
 * <p>Strategy:
 * <ul>
 *   <li>Disable JwtAuthFilter by mocking the {@link JwtDecoder} bean and short-circuiting
 *       {@link com.nxin.agenticorcha.console.config.JwtAuthFilter} via AuthModeResolver=MOCK
 *       (the loopback check is satisfied because MockMvc requests come from 127.0.0.1).</li>
 *   <li>Stub fip endpoints with WireMock and assert the controller JSON shapes
 *       (DTOs + PageResponse wrapper + ErrorResponse on 404).</li>
 * </ul>
 */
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
                "resilience4j.retry.instances.fip-agent.waitDuration=10ms",
                "resilience4j.retry.instances.fip-unified.maxAttempts=1",
                "resilience4j.retry.instances.fip-unified.waitDuration=10ms"
        })
@AutoConfigureMockMvc
class AgentControllerWireMockTest {

    private static WireMockServer wireMock;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    /**
     * JwtDecoder is required by JwtAuthFilter but bypassed in MOCK mode.
     * The mock here only matters for any path that accidentally invokes it
     * (none in these scenarios, but Spring still needs the bean to wire up).
     */
    @MockBean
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
        // Ensure mock principal (with ROLE_admin + ROLE_platform_admin) is bound.
        assertThat(authModeResolver.currentMode().name()).isEqualTo("MOCK");
        // Reset JwtDecoder mock so per-test stubbing is clean.
        org.mockito.Mockito.reset(jwtDecoder);
    }

    @Test
    void listReturnsOneItemWhenFipReturnsSingleAgent() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/agents"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("[{\"agent_id\":\"a1\",\"name\":\"客服助手\",\"description\":\"desc\",\"owner_type\":2,\"owner_id\":\"t1\",\"version_type\":2,\"AGENT_IDENTITY_NAME\":\"AgenticOrcha\",\"updated_at\":1756483200}]")));

        MvcResult result = mvc.perform(get("/api/v1/agents"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        assertThat(body.get("items")).hasSize(1);
        assertThat(body.get("items").get(0).get("id").asText()).isEqualTo("a1");
        assertThat(body.get("items").get(0).get("ownerType").asText()).isEqualTo("PLATFORM");
        assertThat(body.get("items").get(0).get("status").asText()).isEqualTo("RUNNING");
    }

    @Test
    void listRespectsPageAndPageSize() throws Exception {
        StringBuilder body = new StringBuilder("[");
        for (int i = 1; i <= 12; i++) {
            if (i > 1) body.append(",");
            body.append("{\"agent_id\":\"a").append(i).append("\",\"name\":\"n")
                    .append(i).append("\",\"owner_type\":1}");
        }
        body.append("]");
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/agents"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(body.toString())));

        MvcResult result = mvc.perform(get("/api/v1/agents?page=2&pageSize=5"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("page").asInt()).isEqualTo(2);
        assertThat(resp.get("pageSize").asInt()).isEqualTo(5);
        assertThat(resp.get("total").asInt()).isEqualTo(12);
        assertThat(resp.get("totalPages").asInt()).isEqualTo(3);
        assertThat(resp.get("hasNext").asBoolean()).isTrue();
        assertThat(resp.get("items")).hasSize(5);
        assertThat(resp.get("items").get(0).get("id").asText()).isEqualTo("a6");
    }

    @Test
    void getByIdReturnsAgent() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlMatching("/api/agents/a1"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"agent_id\":\"a1\",\"name\":\"alpha\",\"description\":\"d\",\"owner_type\":2,\"owner_id\":\"t1\",\"version_type\":2,\"AGENT_IDENTITY_NAME\":\"AgenticOrcha\",\"updated_at\":1756483200}")));

        MvcResult result = mvc.perform(get("/api/v1/agents/a1"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("id").asText()).isEqualTo("a1");
        assertThat(body.get("name").asText()).isEqualTo("alpha");
        assertThat(body.get("identity").asText()).isEqualTo("AgenticOrcha");
    }

    @Test
    void getByIdReturns404WhenFipReturnsEmptyBody() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlMatching("/api/agents/missing"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{}")));

        MvcResult result = mvc.perform(get("/api/v1/agents/missing"))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void detailJoinsSkillsAndStubsVersionHistory() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlMatching("/api/agents/a1"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"agent_id\":\"a1\",\"name\":\"alpha\",\"owner_type\":2,\"version_type\":2}")));

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/skills"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("[{\"name\":\"skill-x\",\"type\":\"tool\",\"display_name\":\"Skill X\",\"agent_id\":\"a1\"},"
                        + "{\"name\":\"skill-y\",\"type\":\"llm\",\"agent_id\":\"other\"}]")));

        MvcResult result = mvc.perform(get("/api/v1/agents/a1/detail"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("agent").get("id").asText()).isEqualTo("a1");
        assertThat(body.get("skills")).hasSize(1);
        assertThat(body.get("skills").get(0).get("name").asText()).isEqualTo("skill-x");
        assertThat(body.get("versions")).isEmpty();
    }

    /**
     * Sanity check: MOCK auth populates a default principal with ROLE_admin +
     * ROLE_platform_admin, so the {@code @PreAuthorize} gate passes and the
     * controller executes. This is the dev-mode flow; JWT validation is
     * exercised separately in {@code JwtAuthFilterTest}.
     */
    @Test
    void mockPrincipalPassesPreAuthorize() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/agents"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("[]")));

        MvcResult result = mvc.perform(get("/api/v1/agents"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void getByIdReturns404WhenFipReturns404() throws Exception {
        // Phase 3 §4 fix (regression for Phase 2 deviation §5.1): with the
        // single-agent fetch routed through FipAgentRawClient (no circuit
        // breaker), fip's HTTP 404 now reaches the service-layer catch and
        // surfaces as 404 RESOURCE_NOT_FOUND — not 502 FIP_UNREACHABLE.
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlMatching("/api/agents/ghost"))
                .willReturn(aResponse()
                .withStatus(404)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"detail\":\"missing\"}")));

        MvcResult result = mvc.perform(get("/api/v1/agents/ghost"))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }
}