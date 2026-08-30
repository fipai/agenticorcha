package com.nxin.agenticorcha.console.api.v1.builder.knowledge;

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
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.nxin.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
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
class KnowledgeControllerWireMockTest {

    private static WireMockServer wireMock;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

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
        assertThat(authModeResolver.currentMode().name()).isEqualTo("MOCK");
    }

    @Test
    void listReturnsNormalizedKnowledgePage() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/knowledge"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"knowledge_id\":\"k1\",\"name\":\"faq\",\"description\":\"FAQ KB\","
                                + "\"dataset_ids\":[\"d1\",\"d2\"],"
                                + "\"index_config\":{\"type\":\"dense\",\"chunk_size\":512,\"overlap\":50,"
                                + "\"embedding_model\":\"text-embedding-3-small\"},"
                                + "\"retrieval\":{\"strategy\":\"vector\",\"top_k\":5,\"min_score\":0.7}}]")));

        MvcResult result = mvc.perform(get("/api/v1/knowledge"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        JsonNode item = body.get("items").get(0);
        assertThat(item.get("id").asText()).isEqualTo("k1");
        assertThat(item.get("name").asText()).isEqualTo("faq");
        assertThat(item.get("datasetIds")).hasSize(2);
        assertThat(item.get("indexConfig").get("type").asText()).isEqualTo("dense");
        assertThat(item.get("retrieval").get("topK").asInt()).isEqualTo(5);
    }

    @Test
    void listReturnsEmptyPageWhenFipEndpointAbsent() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/knowledge"))
                .willReturn(aResponse().withStatus(502)));

        MvcResult result = mvc.perform(get("/api/v1/knowledge"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(0);
        assertThat(body.get("items")).isEmpty();
    }

    @Test
    void getByIdReturns404WhenMissing() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/knowledge"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

        MvcResult result = mvc.perform(get("/api/v1/knowledge/ghost"))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void createReturnsEchoesRequest() throws Exception {
        String body = "{\"name\":\"new-kb\",\"description\":\"test\",\"datasetIds\":[\"d1\"]}";
        MvcResult result = mvc.perform(post("/api/v1/knowledge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("name").asText()).isEqualTo("new-kb");
        assertThat(resp.get("datasetIds")).hasSize(1);
        assertThat(resp.get("id").asText()).isNotEmpty();
    }

    @Test
    void updateIndexConfigReturnsEchoesRequest() throws Exception {
        String body = "{\"type\":\"sparse\",\"chunkSize\":256,\"overlap\":32,\"embeddingModel\":\"bm25\"}";
        MvcResult result = mvc.perform(put("/api/v1/knowledge/k1/index-config")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("id").asText()).isEqualTo("k1");
        assertThat(resp.get("indexConfig").get("type").asText()).isEqualTo("sparse");
        assertThat(resp.get("indexConfig").get("chunkSize").asInt()).isEqualTo(256);
    }

    @Test
    void deleteReturns204() throws Exception {
        mvc.perform(delete("/api/v1/knowledge/k1"))
                .andExpect(status().isNoContent());
    }
}