package com.fip.agenticorcha.console.api.v1.builder.scheduler;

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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.context.annotation.Import;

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

/**
 * 调度器页面的读写契约。
 *
 * <p>调度任务落在 gateway 的 {@code tasks} 表 —— Console 不建调度表。
 * 这里钉住三件事：转发到 gateway 的路径与 body、gateway 的
 * {@code desc}/{@code time} 字段名要归一成 {@code description}/{@code schedule}、
 * 以及演示数据标记要透传给前端。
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
@AutoConfigureMockMvc
@Import(Phase4BuilderTestSupport.class)
class SchedulerTaskControllerWireMockTest {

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
    void listNormalizesGatewayFieldsAndKeepsDataSource() throws Exception {
        // gateway 的 _serialize_task 用 desc / time；Console 要归一成 description / schedule，
        // 否则前端表格里的描述和调度表达式两列全是空的。
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/tasks"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":1,\"type\":\"cron\",\"name\":\"每日销售日报\","
                                + "\"desc\":\"每天 09:00 自动生成\",\"status\":\"scheduled\","
                                + "\"time\":\"0 9 * * *\",\"dataSource\":\"DEMO\"}]")));

        MvcResult result = mvc.perform(get("/api/v1/scheduler/tasks"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        JsonNode item = body.get("items").get(0);
        assertThat(item.get("id").asText()).isEqualTo("1");
        assertThat(item.get("name").asText()).isEqualTo("每日销售日报");
        assertThat(item.get("description").asText()).isEqualTo("每天 09:00 自动生成");
        assertThat(item.get("schedule").asText()).isEqualTo("0 9 * * *");
        assertThat(item.get("status").asText()).isEqualTo("scheduled");
        assertThat(item.get("dataSource").asText()).isEqualTo("DEMO");
    }

    @Test
    void listReturnsEmptyPageWhenGatewayUnreachable() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/api/v1/tasks"))
                .willReturn(aResponse().withStatus(502)));

        MvcResult result = mvc.perform(get("/api/v1/scheduler/tasks"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isZero();
        assertThat(body.get("items")).isEmpty();
    }

    @Test
    void createForwardsFieldsToGateway() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/api/v1/tasks"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":9,\"type\":\"cron\",\"name\":\"nightly\","
                                + "\"desc\":\"每晚\",\"status\":\"scheduled\",\"time\":\"0 2 * * *\","
                                + "\"dataSource\":\"REAL\"}")));

        MvcResult result = mvc.perform(post("/api/v1/scheduler/tasks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"nightly\",\"type\":\"cron\",\"description\":\"每晚\","
                                + "\"schedule\":\"0 2 * * *\",\"status\":\"scheduled\"}"))
                .andExpect(status().isOk())
                .andReturn();

        wireMock.verify(com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor(urlEqualTo("/api/v1/tasks"))
                .withRequestBody(equalToJson("{\"name\":\"nightly\",\"type\":\"cron\","
                        + "\"description\":\"每晚\",\"schedule\":\"0 2 * * *\",\"status\":\"scheduled\"}",
                        true, true)));

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("id").asText()).isEqualTo("9");
        assertThat(resp.get("schedule").asText()).isEqualTo("0 2 * * *");
        assertThat(resp.get("dataSource").asText()).isEqualTo("REAL");
    }

    @Test
    void updateForwardsBodyAndReturnsUpdatedRow() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.put(urlEqualTo("/api/v1/tasks/9"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":9,\"type\":\"cron\",\"name\":\"nightly\","
                                + "\"desc\":\"每晚 2 点\",\"status\":\"running\",\"time\":\"0 2 * * *\","
                                + "\"dataSource\":\"REAL\"}")));

        MvcResult result = mvc.perform(put("/api/v1/scheduler/tasks/9")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"nightly\",\"type\":\"cron\",\"description\":\"每晚 2 点\","
                                + "\"schedule\":\"0 2 * * *\",\"status\":\"running\"}"))
                .andExpect(status().isOk())
                .andReturn();

        wireMock.verify(putRequestedFor(urlEqualTo("/api/v1/tasks/9"))
                .withRequestBody(equalToJson("{\"name\":\"nightly\",\"type\":\"cron\","
                        + "\"description\":\"每晚 2 点\",\"schedule\":\"0 2 * * *\",\"status\":\"running\"}",
                        true, true)));

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("status").asText()).isEqualTo("running");
        assertThat(resp.get("description").asText()).isEqualTo("每晚 2 点");
    }

    @Test
    void deleteReturns204() throws Exception {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.delete(urlEqualTo("/api/v1/tasks/9"))
                .willReturn(aResponse().withStatus(204)));

        mvc.perform(delete("/api/v1/scheduler/tasks/9"))
                .andExpect(status().isNoContent());
    }
}
