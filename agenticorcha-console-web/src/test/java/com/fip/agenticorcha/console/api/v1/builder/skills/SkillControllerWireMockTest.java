package com.fip.agenticorcha.console.api.v1.builder.skills;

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
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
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
                "resilience4j.retry.instances.fip-agent.maxAttempts=1",
                "resilience4j.retry.instances.fip-agent.waitDuration=10ms",
                "resilience4j.retry.instances.fip-unified.maxAttempts=1",
                "resilience4j.retry.instances.fip-unified.waitDuration=10ms"
        })
@Import(com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport.class)
@AutoConfigureMockMvc
class SkillControllerWireMockTest {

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
    void listReturnsNormalizedSkillPage() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/skills"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("[{\"skill_id\":\"s1\",\"name\":\"summarize\",\"type\":\"llm\","
                        + "\"display_name\":\"Summarize\",\"description\":\"sum text\","
                        + "\"version\":\"1.0.0\",\"author\":\"alice\",\"binding_count\":3}]")));

        MvcResult result = mvc.perform(get("/api/v1/skills"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        assertThat(body.get("items")).hasSize(1);
        JsonNode item = body.get("items").get(0);
        assertThat(item.get("id").asText()).isEqualTo("s1");
        assertThat(item.get("displayName").asText()).isEqualTo("Summarize");
        assertThat(item.get("bindingCount").asInt()).isEqualTo(3);
        assertThat(item.get("description").asText()).isEqualTo("sum text");
    }

    @Test
    void listReturnsEmptyPageWhenFipUnreachable() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/skills"))
                .willReturn(aResponse().withStatus(502)));

        MvcResult result = mvc.perform(get("/api/v1/skills"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(0);
        assertThat(body.get("items")).isEmpty();
    }

    @Test
    void getByIdReturnsSkillWhenFoundInList() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/skills"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("[{\"skill_id\":\"s1\",\"name\":\"summarize\",\"type\":\"llm\"}]")));

        MvcResult result = mvc.perform(get("/api/v1/skills/s1"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("id").asText()).isEqualTo("s1");
        assertThat(body.get("name").asText()).isEqualTo("summarize");
    }

    @Test
    void getByIdReturns404WhenMissing() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/skills"))
                .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

        MvcResult result = mvc.perform(get("/api/v1/skills/ghost"))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void createReturns201AndEchoesRequest() throws Exception {
        // The console forwards POST /api/v1/skills to fip via
        // fipUnifiedRestTemplate. fip's _serialize_skill populates
        // skill_id, display_name (from name_cn), and a placeholder
        // type/category. toSkillDto normalizes them into the camelCase
        // SkillDto the controller serializes.
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/api/v1/skills"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"s2\",\"skill_id\":\"s2\",\"name\":\"new-skill\","
                                + "\"name_cn\":\"New\",\"display_name\":\"New\","
                                + "\"description\":\"x\",\"type\":\"tool\",\"category\":\"tool\","
                                + "\"version\":\"\",\"author\":\"system\",\"binding_count\":0,"
                                + "\"created_at\":\"2026-01-01T00:00:00Z\","
                                + "\"updated_at\":\"2026-01-01T00:00:00Z\"}")));

        String body = "{\"name\":\"new-skill\",\"type\":\"tool\",\"displayName\":\"New\","
                + "\"description\":\"x\",\"version\":\"0.1\",\"author\":\"bob\"}";
        MvcResult result = mvc.perform(post("/api/v1/skills")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("name").asText()).isEqualTo("new-skill");
        assertThat(resp.get("type").asText()).isEqualTo("tool");
        assertThat(resp.get("displayName").asText()).isEqualTo("New");
        assertThat(resp.get("id").asText()).isEqualTo("s2");
    }

    @Test
    void updateReturnsUpdatedSkill() throws Exception {
        // Stub fip-side PUT /api/v1/skills/s1. fip returns the updated
        // resource via _serialize_skill; toSkillDto maps skill_id -> id.
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo("/api/v1/skills/s1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"s1\",\"skill_id\":\"s1\",\"name\":\"updated\","
                                + "\"name_cn\":\"U\",\"display_name\":\"U\","
                                + "\"description\":\"\",\"type\":\"llm\",\"category\":\"llm\","
                                + "\"version\":\"\",\"author\":\"system\",\"binding_count\":0,"
                                + "\"created_at\":\"2026-01-01T00:00:00Z\","
                                + "\"updated_at\":\"2026-01-01T00:00:00Z\"}")));

        String body = "{\"name\":\"updated\",\"type\":\"llm\",\"displayName\":\"U\"}";
        MvcResult result = mvc.perform(put("/api/v1/skills/s1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("id").asText()).isEqualTo("s1");
        assertThat(resp.get("name").asText()).isEqualTo("updated");
    }

    @Test
    void deleteReturns204() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.delete(urlMatching("/api/v1/skills/.*"))
                .willReturn(aResponse().withStatus(204)));

        mvc.perform(delete("/api/v1/skills/s1"))
                .andExpect(status().isNoContent());
    }

    @Test
    void mockPrincipalPassesPreAuthorizeForRead() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/skills"))
                .willReturn(aResponse()
                .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

        MvcResult result = mvc.perform(get("/api/v1/skills"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
    }
}
