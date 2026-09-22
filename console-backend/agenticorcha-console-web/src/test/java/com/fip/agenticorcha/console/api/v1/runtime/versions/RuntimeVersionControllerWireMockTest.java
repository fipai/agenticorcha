package com.fip.agenticorcha.console.api.v1.runtime.versions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.api.v1.runtime.versions.domain.RuntimeVersion;
import com.fip.agenticorcha.console.api.v1.runtime.versions.repo.RuntimeVersionRepository;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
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
import static org.mockito.Mockito.when;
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
                "agenticorcha.auth.mode=MOCK"
        })
@AutoConfigureMockMvc
@Import(Phase4BuilderTestSupport.class)
class RuntimeVersionControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @org.springframework.beans.factory.annotation.Autowired
    private RuntimeVersionRepository repo;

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

    private RuntimeVersion sampleVersion(String agent, String version, boolean active) {
        RuntimeVersion v = new RuntimeVersion();
        v.setId(UUID.randomUUID());
        v.setAgentId(agent);
        v.setVersion(version);
        v.setCompatibility("compatible");
        v.setActive(active);
        v.setReleasedAt(Instant.parse("2026-08-30T10:00:00Z"));
        v.setAuthor("alice");
        return v;
    }

    @Test
    void listReturnsAllVersions() throws Exception {
        when(repo.findAllByOrderByReleasedAtDesc())
                .thenReturn(List.of(sampleVersion("a1", "1.0.0", true),
                        sampleVersion("a1", "0.9.0", false)));

        MvcResult result = mvc.perform(get("/api/v1/runtime/versions"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(2);
        assertThat(body.get("items")).hasSize(2);
    }

    @Test
    void getByIdReturnsVersion() throws Exception {
        UUID id = UUID.randomUUID();
        RuntimeVersion v = sampleVersion("a1", "1.0.0", true);
        v.setId(id);
        when(repo.findById(id)).thenReturn(Optional.of(v));

        MvcResult result = mvc.perform(get("/api/v1/runtime/versions/" + id))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("agentId").asText()).isEqualTo("a1");
        assertThat(body.get("version").asText()).isEqualTo("1.0.0");
        assertThat(body.get("active").asBoolean()).isTrue();
    }

    @Test
    void getByIdReturns404WhenMissing() throws Exception {
        UUID id = UUID.randomUUID();
        when(repo.findById(id)).thenReturn(Optional.empty());

        MvcResult result = mvc.perform(get("/api/v1/runtime/versions/" + id))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void createPersistsAndReturnsDto() throws Exception {
        when(repo.save(any(RuntimeVersion.class))).thenAnswer(inv -> inv.getArgument(0));

        MvcResult result = mvc.perform(post("/api/v1/runtime/versions")
                        .param("agentId", "a1")
                        .param("version", "1.0.1")
                        .param("compatibility", "breaking")
                        .param("active", "true"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("agentId").asText()).isEqualTo("a1");
        assertThat(body.get("version").asText()).isEqualTo("1.0.1");
        assertThat(body.get("compatibility").asText()).isEqualTo("breaking");
        assertThat(body.get("active").asBoolean()).isTrue();
        assertThat(body.get("id").asText()).isNotEmpty();
    }

    @Test
    void rollbackActivatesTargetAndDeactivatesOthers() throws Exception {
        UUID targetId = UUID.randomUUID();
        RuntimeVersion target = sampleVersion("a1", "0.9.0", false);
        target.setId(targetId);
        RuntimeVersion active = sampleVersion("a1", "1.0.0", true);
        when(repo.findById(targetId)).thenReturn(Optional.of(target));
        when(repo.findByAgentIdOrderByReleasedAtDesc("a1"))
                .thenReturn(List.of(active, target));
        when(repo.save(any(RuntimeVersion.class))).thenAnswer(inv -> inv.getArgument(0));

        MvcResult result = mvc.perform(put("/api/v1/runtime/versions/" + targetId + "/rollback"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("active").asBoolean()).isTrue();
        assertThat(body.get("id").asText()).isEqualTo(targetId.toString());
        org.mockito.Mockito.verify(repo).save(org.mockito.ArgumentMatchers.argThat(
                (RuntimeVersion v) -> v.getId().equals(active.getId()) && !v.isActive()));
    }
}
