package com.fip.agenticorcha.console.api.v1.builder.channels;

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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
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
@Import(com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport.class)
@AutoConfigureMockMvc
class ChannelControllerWireMockTest {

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
    void listReturnsGatewayChannels() throws Exception {
        // gateway 的 /api/v1/channels 返回分页对象，桩要照抄线上形状。
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"items\":[{\"id\":\"1\",\"name\":\"slack-main\",\"displayName\":\"Slack Main\","
                                + "\"type\":\"slack\",\"enabled\":true,\"status\":\"healthy\"}],\"total\":1}")));

        MvcResult result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/channels"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        assertThat(body.get("items")).hasSize(1);
        assertThat(body.get("items").get(0).get("name").asText()).isEqualTo("slack-main");
        assertThat(body.get("items").get(0).get("displayName").asText()).isEqualTo("Slack Main");
    }

    @Test
    void getByIdReturnsGatewayChannel() throws Exception {
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels/c-1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"c-1\",\"name\":\"slack-main\",\"displayName\":\"Slack Main\","
                                + "\"type\":\"slack\",\"enabled\":true,\"status\":\"healthy\"}")));

        MvcResult result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/channels/c-1"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("id").asText()).isEqualTo("c-1");
        assertThat(resp.get("name").asText()).isEqualTo("slack-main");
        assertThat(resp.get("type").asText()).isEqualTo("slack");
    }

    @Test
    void getByIdReturns404WhenGatewayReturns404() throws Exception {
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels/ghost"))
                .willReturn(aResponse().withStatus(404)));

        MvcResult result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/channels/ghost"))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void createForwardsToGatewayAndEchoesResponse() throws Exception {
        wireMock.stubFor(post(urlEqualTo("/api/v1/channels"))
                .withRequestBody(equalToJson("{\"name\":\"webhook-1\",\"displayName\":\"Webhook 1\","
                        + "\"type\":\"webhook\",\"enabled\":true}", true, true))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"cw-99\",\"name\":\"webhook-1\",\"displayName\":\"Webhook 1\","
                                + "\"type\":\"webhook\",\"enabled\":true,\"status\":\"unknown\"}")));

        String body = "{\"name\":\"webhook-1\",\"displayName\":\"Webhook 1\",\"type\":\"webhook\","
                + "\"config\":{\"url\":\"https://hooks.example.com/x\"},\"enabled\":true}";
        MvcResult result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/channels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("id").asText()).isEqualTo("cw-99");
        assertThat(resp.get("name").asText()).isEqualTo("webhook-1");
        assertThat(resp.get("type").asText()).isEqualTo("webhook");
        assertThat(resp.get("enabled").asBoolean()).isTrue();
    }

    @Test
    void updateForwardsToGateway() throws Exception {
        wireMock.stubFor(put(urlEqualTo("/api/v1/channels/c-1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"c-1\",\"name\":\"slack-main\",\"displayName\":\"Slack Main Renamed\","
                                + "\"type\":\"slack\",\"enabled\":true,\"status\":\"healthy\"}")));

        String body = "{\"name\":\"slack-main\",\"displayName\":\"Slack Main Renamed\",\"type\":\"slack\",\"enabled\":true}";
        MvcResult result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/v1/channels/c-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("displayName").asText()).isEqualTo("Slack Main Renamed");
    }

    @Test
    void deleteForwardsToGateway() throws Exception {
        wireMock.stubFor(delete(urlEqualTo("/api/v1/channels/c-1"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"ok\":true,\"id\":\"c-1\"}")));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/v1/channels/c-1"))
                .andExpect(status().isNoContent());
    }

    @Test
    void mockPrincipalPassesPreAuthorize() throws Exception {
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

        MvcResult result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/channels"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
    }
}
