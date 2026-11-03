package com.fip.agenticorcha.console.api.v1;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Console → gateway 直通面的契约测试。
 *
 * <p>这些端点(SKILL 绑定 / 资源 / 会话 / eval / 配置 KV)在 gateway 侧是原生资源,
 * Console 后端只做「带租户与 internal token 的转发」—— 行内容原样透传,
 * gateway 打的 {@code dataSource} 标记才不会在后端被抹掉。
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
                "resilience4j.retry.instances.fip-unified.maxAttempts=1",
                "resilience4j.retry.instances.fip-unified.waitDuration=10ms"
        })
@Import(Phase4BuilderTestSupport.class)
@AutoConfigureMockMvc
class GatewayProxyControllerWireMockTest {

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
    void skillBindingsPassThroughDataSourceMark() throws Exception {
        wireMock.stubFor(WireMock.get(urlEqualTo("/api/v1/skills/7/bindings"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"agent_id\":\"a1\",\"name\":\"alpha\",\"dataSource\":\"DEMO\"}]")));

        MvcResult result = mvc.perform(get("/api/v1/skills/7/bindings"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body).hasSize(1);
        assertThat(body.get(0).get("agent_id").asText()).isEqualTo("a1");
        assertThat(body.get(0).get("dataSource").asText()).isEqualTo("DEMO");
    }

    @Test
    void resourcesAreProxiedWithTypeAndPaging() throws Exception {
        wireMock.stubFor(WireMock.get(urlEqualTo("/api/v1/resources?type=kb&page=1&page_size=20"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":1,\"title\":\"kb-a\",\"type\":\"kb\",\"dataSource\":\"REAL\"}]")));

        MvcResult result = mvc.perform(get("/api/v1/resources"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body).hasSize(1);
        assertThat(body.get(0).get("title").asText()).isEqualTo("kb-a");
    }

    @Test
    void sessionsAreProxiedWithDataSourceMark() throws Exception {
        wireMock.stubFor(WireMock.get(urlEqualTo("/api/v1/sessions?page=1&page_size=20&paginated=true"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"items\":[{\"id\":\"sess-1\",\"title\":\"demo\",\"dataSource\":\"DEMO\"}],"
                                + "\"total\":1,\"page\":1,\"page_size\":20}")));

        MvcResult result = mvc.perform(get("/api/v1/sessions"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("items")).hasSize(1);
        assertThat(body.get("items").get(0).get("dataSource").asText()).isEqualTo("DEMO");
        assertThat(body.get("total").asInt()).isEqualTo(1);
    }

    @Test
    void evalRunsAreListedAndCreated() throws Exception {
        wireMock.stubFor(WireMock.get(urlEqualTo("/api/v1/eval/runs?limit=50"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"items\":[{\"id\":1,\"name\":\"baseline\",\"passRate\":80.0}],\"total\":1}")));
        wireMock.stubFor(WireMock.post(urlEqualTo("/api/v1/eval/runs"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":2,\"name\":\"quick check\",\"passRate\":60.0}")));

        MvcResult list = mvc.perform(get("/api/v1/eval/runs"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode listBody = mapper.readTree(list.getResponse().getContentAsString());
        assertThat(listBody.get("items")).hasSize(1);
        assertThat(listBody.get("items").get(0).get("passRate").asDouble()).isEqualTo(80.0);

        MvcResult created = mvc.perform(post("/api/v1/eval/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"quick check\",\"targetKind\":\"agent\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode createdBody = mapper.readTree(created.getResponse().getContentAsString());
        assertThat(createdBody.get("name").asText()).isEqualTo("quick check");
    }

    @Test
    void configKvIsReadWrittenAndDeleted() throws Exception {
        wireMock.stubFor(WireMock.get(urlEqualTo("/api/v1/config/kv"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"items\":[{\"key\":\"rag.top_k\",\"value\":\"5\",\"valueType\":\"int\","
                                + "\"isSecret\":false,\"category\":\"rag\"}],\"total\":1}")));
        wireMock.stubFor(WireMock.get(urlEqualTo("/api/v1/config/kv/rag.top_k"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"key\":\"rag.top_k\",\"value\":\"5\",\"valueType\":\"int\"}")));
        wireMock.stubFor(WireMock.put(urlEqualTo("/api/v1/config/kv/rag.top_k"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"key\":\"rag.top_k\",\"value\":\"8\",\"valueType\":\"int\"}")));
        wireMock.stubFor(WireMock.delete(urlEqualTo("/api/v1/config/kv/rag.top_k"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"ok\":true}")));

        MvcResult list = mvc.perform(get("/api/v1/config/kv"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode listBody = mapper.readTree(list.getResponse().getContentAsString());
        assertThat(listBody.get("items")).hasSize(1);
        assertThat(listBody.get("items").get(0).get("key").asText()).isEqualTo("rag.top_k");

        MvcResult detail = mvc.perform(get("/api/v1/config/kv/rag.top_k"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(mapper.readTree(detail.getResponse().getContentAsString())
                .get("value").asText()).isEqualTo("5");

        MvcResult saved = mvc.perform(put("/api/v1/config/kv/rag.top_k")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"8\",\"valueType\":\"int\"}"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(mapper.readTree(saved.getResponse().getContentAsString())
                .get("value").asText()).isEqualTo("8");

        mvc.perform(delete("/api/v1/config/kv/rag.top_k"))
                .andExpect(status().isNoContent());
    }
}
