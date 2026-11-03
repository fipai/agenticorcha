package com.fip.agenticorcha.console.api.v1.builder.triggers;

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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
                "resilience4j.retry.instances.fip-unified.maxAttempts=1",
                "resilience4j.retry.instances.fip-unified.waitDuration=10ms"
        })
@AutoConfigureMockMvc
@Import(Phase4BuilderTestSupport.class)
class TriggerControllerWireMockTest {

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

    @Test
    void listReturnsNormalizedTriggerPage() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/triggers"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"trigger_id\":\"t1\",\"name\":\"cron-1\",\"type\":\"cron\","
                                + "\"schedule\":\"0 0 * * * ?\",\"agent_id\":\"a1\",\"enabled\":true}]")));

        MvcResult result = mvc.perform(get("/api/v1/triggers"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        JsonNode item = body.get("items").get(0);
        assertThat(item.get("id").asText()).isEqualTo("t1");
        assertThat(item.get("name").asText()).isEqualTo("cron-1");
        assertThat(item.get("type").asText()).isEqualTo("cron");
        assertThat(item.get("schedule").asText()).isEqualTo("0 0 * * * ?");
        assertThat(item.get("enabled").asBoolean()).isTrue();
    }

    @Test
    void listReturnsEmptyPageWhenFipEndpointAbsent() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/triggers"))
                .willReturn(aResponse().withStatus(502)));

        MvcResult result = mvc.perform(get("/api/v1/triggers"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(0);
        assertThat(body.get("items")).isEmpty();
    }

    @Test
    void getByIdReturns404WhenMissing() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/triggers"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

        MvcResult result = mvc.perform(get("/api/v1/triggers/ghost"))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void createReturnsEchoesRequest() throws Exception {
        // The console forwards POST /api/v1/triggers to fip via
        // fipUnifiedRestTemplate. fip's _serialize_trigger populates
        // name / type / schedule / agent_id / enabled from the real
        // triggers table. toTriggerDto maps trigger_id -> id and keeps
        // enabled.
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/api/v1/triggers"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"t1\",\"trigger_id\":\"t1\",\"name\":\"new-trigger\","
                                + "\"schedule\":\"/hooks/x\",\"agent_id\":\"a1\","
                                + "\"type\":\"webhook\",\"enabled\":true,"
                                + "\"created_at\":\"2026-01-01T00:00:00Z\","
                                + "\"updated_at\":\"2026-01-01T00:00:00Z\"}")));

        String body = "{\"name\":\"new-trigger\",\"type\":\"webhook\",\"schedule\":\"/hooks/x\",\"agentId\":\"a1\"}";
        MvcResult result = mvc.perform(post("/api/v1/triggers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        // 创建走真列契约：name / type / schedule / agent_id / enabled。
        // 早先这里塞的是 notification 模型的 title / description，gateway
        // 的 triggers 表接进去之后新建直接 400。
        wireMock.verify(com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor(urlEqualTo("/api/v1/triggers"))
                .withRequestBody(equalToJson("{\"name\":\"new-trigger\",\"type\":\"webhook\","
                        + "\"schedule\":\"/hooks/x\",\"agent_id\":\"a1\",\"enabled\":true}", true, true)));

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("name").asText()).isEqualTo("new-trigger");
        assertThat(resp.get("type").asText()).isEqualTo("webhook");
        assertThat(resp.get("schedule").asText()).isEqualTo("/hooks/x");
        assertThat(resp.get("agentId").asText()).isEqualTo("a1");
        assertThat(resp.get("enabled").asBoolean()).isTrue();
    }

    @Test
    void updateWithOnlyEnabledForwardsPartialBody() throws Exception {
        // 前端「停用 / 启用」只发 { enabled }。Console 必须原样转给 gateway ——
        // 补上 name / type / schedule 会把没传的字段写成空串，把真配置冲掉。
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo("/api/v1/triggers/t1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"trigger_id\":\"t1\",\"name\":\"cron-1\",\"type\":\"cron\","
                                + "\"schedule\":\"0 0 * * * ?\",\"agent_id\":\"a1\",\"enabled\":false}")));

        MvcResult result = mvc.perform(put("/api/v1/triggers/t1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andReturn();

        wireMock.verify(putRequestedFor(urlEqualTo("/api/v1/triggers/t1"))
                .withRequestBody(equalToJson("{\"enabled\":false}", true, true)));

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("enabled").asBoolean()).isFalse();
        // 没传的字段不该被补成默认值
        assertThat(resp.get("name").asText()).isEqualTo("cron-1");
        assertThat(resp.get("schedule").asText()).isEqualTo("0 0 * * * ?");
    }

    @Test
    void deleteReturns204() throws Exception {
        // Stub fip-side DELETE; fip returns 204 No Content on success.
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.delete(urlEqualTo("/api/v1/triggers/t1"))
                .willReturn(aResponse().withStatus(204)));

        mvc.perform(delete("/api/v1/triggers/t1"))
                .andExpect(status().isNoContent());
    }
}