package com.fip.agenticorcha.console.api.v1.builder.scheduler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.scheduler.dto.SchedulerJobDto;
import com.fip.agenticorcha.console.api.v1.builder.scheduler.service.SchedulerJobGateway;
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

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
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
class SchedulerControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    /**
     * The gateway is mocked so the test does not need the chat-service
     * scheduler (Quartz + DAOs) on the runtime classpath. In production
     * {@code ChatServiceSchedulerJobGateway} is wired instead.
     */
    @Autowired
    private SchedulerJobGateway gateway;

    @DynamicPropertySource
    static void overrideFipBaseUrl(DynamicPropertyRegistry registry) {
        registry.add("agenticorcha.fip.agent-base-url", () -> "http://localhost:0");
        registry.add("agenticorcha.fip.unified-base-url", () -> "http://localhost:0");
        registry.add("agenticorcha.fip.directllm-base-url", () -> "http://localhost:0");
    }

    @BeforeEach
    void resetStubs() {
        assertThat(authModeResolver.currentMode().name()).isEqualTo("MOCK");
    }

    @Test
    void listReturnsEmptyPageWhenNoJobs() throws Exception {
        when(gateway.list(any())).thenReturn(List.of());

        MvcResult result = mvc.perform(get("/api/v1/scheduler/jobs"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(0);
        assertThat(body.get("items")).isEmpty();
    }

    @Test
    void listReturnsJobsForTenant() throws Exception {
        SchedulerJobDto job = new SchedulerJobDto("42", "daily", "0 0 * * * ?",
                "agent", "a1", "running", null, Instant.now());
        when(gateway.list(any())).thenReturn(List.of(job));

        MvcResult result = mvc.perform(get("/api/v1/scheduler/jobs"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        JsonNode item = body.get("items").get(0);
        assertThat(item.get("id").asText()).isEqualTo("42");
        assertThat(item.get("name").asText()).isEqualTo("daily");
        assertThat(item.get("status").asText()).isEqualTo("running");
    }

    @Test
    void getByIdReturns404WhenMissing() throws Exception {
        when(gateway.get(any(), eq("ghost"))).thenReturn(Optional.empty());

        MvcResult result = mvc.perform(get("/api/v1/scheduler/jobs/ghost"))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void createReturnsJobDto() throws Exception {
        SchedulerJobDto created = new SchedulerJobDto("99", "hourly", "0 * * * * ?",
                "agent", "a1", "running", null, null);
        when(gateway.create(any(), eq("hourly"), eq("0 * * * * ?"), any(), any())).thenReturn(created);

        String body = "{\"name\":\"hourly\",\"cron\":\"0 * * * * ?\",\"targetType\":\"agent\",\"targetId\":\"a1\"}";
        MvcResult result = mvc.perform(post("/api/v1/scheduler/jobs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("id").asText()).isEqualTo("99");
        assertThat(resp.get("cron").asText()).isEqualTo("0 * * * * ?");
    }

    @Test
    void toggleReturnsUpdatedJob() throws Exception {
        when(gateway.toggle(any(), eq("42"))).thenReturn(true);
        SchedulerJobDto paused = new SchedulerJobDto("42", "daily", "0 0 * * * ?",
                "agent", "a1", "paused", null, null);
        when(gateway.get(any(), eq("42"))).thenReturn(Optional.of(paused));

        MvcResult result = mvc.perform(put("/api/v1/scheduler/jobs/42/toggle"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("id").asText()).isEqualTo("42");
        assertThat(resp.get("status").asText()).isEqualTo("paused");
    }

    @Test
    void deleteReturns204() throws Exception {
        when(gateway.delete(any(), eq("42"))).thenReturn(true);

        mvc.perform(delete("/api/v1/scheduler/jobs/42"))
                .andExpect(status().isNoContent());
    }
}