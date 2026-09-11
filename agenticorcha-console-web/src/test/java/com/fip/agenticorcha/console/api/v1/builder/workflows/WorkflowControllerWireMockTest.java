package com.fip.agenticorcha.console.api.v1.builder.workflows;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.workflows.domain.ConsoleWorkflow;
import com.fip.agenticorcha.console.api.v1.builder.workflows.repo.ConsoleWorkflowRepository;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
class WorkflowControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private ConsoleWorkflowRepository repo;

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
    void listReturnsEmptyPageWhenNoWorkflows() throws Exception {
        when(repo.findByTenantIdOrderByUpdatedAtDesc(any())).thenReturn(List.of());

        MvcResult result = mvc.perform(get("/api/v1/workflows"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(0);
        assertThat(body.get("items")).isEmpty();
    }

    @Test
    void listReturnsWorkflowsForTenant() throws Exception {
        ConsoleWorkflow wf = new ConsoleWorkflow();
        wf.setId(UUID.randomUUID());
        wf.setTenantId("default-tenant");
        wf.setName("linear-flow");
        wf.setDescription("linear");
        wf.setNodes("[{\"id\":\"n1\",\"type\":\"start\",\"name\":\"Start\",\"config\":{}}]");
        wf.setEdges("[{\"from\":\"n1\",\"to\":\"n2\",\"condition\":null}]");
        wf.setEntryNodeId("n1");
        wf.setPublished(false);
        Instant now = Instant.now();
        wf.setCreatedAt(now);
        wf.setUpdatedAt(now);
        when(repo.findByTenantIdOrderByUpdatedAtDesc(any())).thenReturn(List.of(wf));

        MvcResult result = mvc.perform(get("/api/v1/workflows"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        JsonNode item = body.get("items").get(0);
        assertThat(item.get("name").asText()).isEqualTo("linear-flow");
        assertThat(item.get("nodes")).hasSize(1);
        assertThat(item.get("edges")).hasSize(1);
        assertThat(item.get("entryNodeId").asText()).isEqualTo("n1");
    }

    @Test
    void getByIdReturns404WhenMissing() throws Exception {
        UUID id = UUID.randomUUID();
        when(repo.findByTenantIdAndId(any(), eq(id))).thenReturn(Optional.empty());

        MvcResult result = mvc.perform(get("/api/v1/workflows/" + id))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void createPersistsAndReturnsDto() throws Exception {
        when(repo.save(any(ConsoleWorkflow.class))).thenAnswer(inv -> inv.getArgument(0));

        String body = "{\"name\":\"new-flow\",\"description\":\"x\","
                + "\"nodes\":[{\"id\":\"n1\",\"type\":\"start\",\"name\":\"Start\",\"config\":{}}],"
                + "\"edges\":[],\"entryNodeId\":\"n1\",\"published\":false}";
        MvcResult result = mvc.perform(post("/api/v1/workflows")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("name").asText()).isEqualTo("new-flow");
        assertThat(resp.get("entryNodeId").asText()).isEqualTo("n1");
        assertThat(resp.get("id").asText()).isNotEmpty();
    }

    @Test
    void deleteReturns204() throws Exception {
        UUID id = UUID.randomUUID();
        ConsoleWorkflow wf = new ConsoleWorkflow();
        wf.setId(id);
        wf.setTenantId("default-tenant");
        wf.setName("to-delete");
        wf.setNodes("[]");
        wf.setEdges("[]");
        when(repo.findByTenantIdAndId(any(), eq(id))).thenReturn(Optional.of(wf));

        mvc.perform(delete("/api/v1/workflows/" + id))
                .andExpect(status().isNoContent());
    }
}