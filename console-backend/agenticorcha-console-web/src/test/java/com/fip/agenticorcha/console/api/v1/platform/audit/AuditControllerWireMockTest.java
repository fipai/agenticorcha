package com.fip.agenticorcha.console.api.v1.platform.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.api.v1.platform.audit.domain.AuditLog;
import com.fip.agenticorcha.console.api.v1.platform.audit.repo.AuditLogRepository;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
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
                "agenticorcha.auth.mode=MOCK"
        })
@AutoConfigureMockMvc
@Import(Phase4BuilderTestSupport.class)
class AuditControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @org.springframework.beans.factory.annotation.Autowired
    private AuditLogRepository repo;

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

    private AuditLog sampleLog(String action, String resource) {
        AuditLog l = new AuditLog();
        l.setId(UUID.randomUUID());
        l.setTimestamp(Instant.parse("2026-08-30T10:00:00Z"));
        l.setActorId("u-1");
        l.setActorName("alice");
        l.setAction(action);
        l.setResource(resource);
        l.setResourceId("r-1");
        l.setTenantId("default-tenant");
        l.setBeforeState("{\"name\":\"old\"}");
        l.setAfterState("{\"name\":\"new\"}");
        l.setIpAddress("127.0.0.1");
        l.setUserAgent("test-agent");
        return l;
    }

    @Test
    void listReturnsPageOfAuditLogs() throws Exception {
        Page<AuditLog> page = new PageImpl<>(List.of(
                sampleLog("CREATE_USER", "user"),
                sampleLog("DELETE_TENANT", "tenant")));
        when(repo.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        MvcResult result = mvc.perform(get("/api/v1/audit/logs")
                        .param("from", "2026-08-30T00:00:00Z")
                        .param("to", "2026-08-30T23:59:59Z"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(2);
        assertThat(body.get("items")).hasSize(2);
        assertThat(body.get("items").get(0).get("action").asText()).isEqualTo("CREATE_USER");
        assertThat(body.get("items").get(0).get("before").get("name").asText()).isEqualTo("old");
        assertThat(body.get("items").get(0).get("after").get("name").asText()).isEqualTo("new");
    }

    @Test
    void listAppliesMultiDimensionalFiltersViaSpec() throws Exception {
        when(repo.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get("/api/v1/audit/logs")
                        .param("from", "2026-08-30T00:00:00Z")
                        .param("to", "2026-08-30T23:59:59Z")
                        .param("actorId", "u-1")
                        .param("action", "CREATE_USER")
                        .param("resource", "user")
                        .param("tenantId", "default-tenant"))
                .andExpect(status().isOk());

        ArgumentCaptor<Specification<AuditLog>> specCaptor = ArgumentCaptor.forClass(Specification.class);
        verify(repo).findAll(specCaptor.capture(), any(Pageable.class));
        assertThat(specCaptor.getValue()).isNotNull();
    }

    @Test
    void listValidatesFromAfterTo() throws Exception {
        mvc.perform(get("/api/v1/audit/logs")
                        .param("from", "2026-08-30T12:00:00Z")
                        .param("to", "2026-08-30T06:00:00Z"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getByIdReturnsLog() throws Exception {
        UUID id = UUID.randomUUID();
        AuditLog log = sampleLog("CREATE_USER", "user");
        log.setId(id);
        when(repo.findById(id)).thenReturn(Optional.of(log));

        MvcResult result = mvc.perform(get("/api/v1/audit/logs/" + id))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("action").asText()).isEqualTo("CREATE_USER");
        assertThat(body.get("actorName").asText()).isEqualTo("alice");
    }

    @Test
    void getByIdReturns404WhenMissing() throws Exception {
        UUID id = UUID.randomUUID();
        when(repo.findById(id)).thenReturn(Optional.empty());

        MvcResult result = mvc.perform(get("/api/v1/audit/logs/" + id))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }
}
