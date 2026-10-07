package com.fip.agenticorcha.console.api.v1.platform.permissions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.api.v1.platform.permissions.domain.PlatformRole;
import com.fip.agenticorcha.console.api.v1.platform.permissions.repo.PlatformRoleRepository;
import com.fip.agenticorcha.console.api.v1.platform.permissions.service.PermissionService;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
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
                "agenticorcha.auth.mode=MOCK"
        })
@AutoConfigureMockMvc
@Import(Phase4BuilderTestSupport.class)
class PermissionControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @org.springframework.beans.factory.annotation.Autowired
    private PlatformRoleRepository repo;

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

    private PlatformRole sampleRole(String name, String permJson) {
        PlatformRole r = new PlatformRole();
        r.setId(UUID.randomUUID());
        r.setTenantId("default-tenant");
        r.setName(name);
        r.setPermissions(permJson);
        r.setCreatedAt(Instant.parse("2026-08-30T10:00:00Z"));
        return r;
    }

    @Test
    void catalogReturnsStaticList() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/permissions"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        // 18 entries defined in PermissionService.PERMISSION_CATALOG
        assertThat(body).isNotEmpty();
        assertThat(body.size()).isGreaterThanOrEqualTo(18);
        // Each entry has the expected fields
        JsonNode first = body.get(0);
        assertThat(first.get("id").asText()).isNotEmpty();
        assertThat(first.get("resource").asText()).isNotEmpty();
        assertThat(first.get("action").asText()).isNotEmpty();
    }

    @Test
    void getByIdReturnsPermission() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/permissions/agent.read"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("resource").asText()).isEqualTo("agent");
        assertThat(body.get("action").asText()).isEqualTo("read");
    }

    @Test
    void getByIdReturns404WhenUnknown() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/permissions/does.not.exist"))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void listRolesReturnsTenantAndGlobal() throws Exception {
        when(repo.findByTenantIdOrderByCreatedAtDesc("default-tenant"))
                .thenReturn(List.of(sampleRole("editor", "[\"agent.read\",\"agent.write\"]")));
        when(repo.findByTenantIdIsNullOrderByCreatedAtDesc())
                .thenReturn(List.of());

        MvcResult result = mvc.perform(get("/api/v1/permissions/roles"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        JsonNode item = body.get("items").get(0);
        assertThat(item.get("name").asText()).isEqualTo("editor");
        assertThat(item.get("permissions")).hasSize(2);
    }

    @Test
    void createRolePersists() throws Exception {
        when(repo.findByTenantIdAndName(any(), any())).thenReturn(Optional.empty());
        when(repo.save(any(PlatformRole.class))).thenAnswer(inv -> inv.getArgument(0));

        String body = "{\"name\":\"viewer\",\"tenantId\":\"default-tenant\",\"permissionIds\":[\"agent.read\",\"skill.read\"]}";
        MvcResult result = mvc.perform(post("/api/v1/permissions/roles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("name").asText()).isEqualTo("viewer");
        assertThat(resp.get("permissions")).hasSize(2);
    }

    @Test
    void createRoleRejectsUnknownPermissionId() throws Exception {
        String body = "{\"name\":\"viewer\",\"tenantId\":\"default-tenant\",\"permissionIds\":[\"unknown.perm\"]}";
        MvcResult result = mvc.perform(post("/api/v1/permissions/roles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("errorCode").asText()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void deleteRoleReturns204() throws Exception {
        UUID id = UUID.randomUUID();
        when(repo.findById(id)).thenReturn(Optional.of(sampleRole("to-delete", "[]")));

        mvc.perform(delete("/api/v1/permissions/roles/" + id).with(asOwner()))
                .andExpect(status().isNoContent());
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor asOwner() {
        UserPrincipal owner = new UserPrincipal(
                "alice", "alice", "default-tenant",
                java.util.Set.of("owner"), java.util.Set.of("platform_admin"),
                java.util.Set.of("agenticorcha"), "MOCK",
                "Alice", "", "");
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                owner, "MOCK", owner.authorities());
        return SecurityMockMvcRequestPostProcessors.authentication(auth);
    }

    @Test
    void updateRoleModifiesFields() throws Exception {
        UUID id = UUID.randomUUID();
        PlatformRole r = sampleRole("editor", "[\"agent.read\"]");
        r.setId(id);
        when(repo.findById(id)).thenReturn(Optional.of(r));
        when(repo.save(any(PlatformRole.class))).thenAnswer(inv -> inv.getArgument(0));

        String body = "{\"name\":\"editor\",\"permissionIds\":[\"agent.read\",\"agent.write\"]}";
        MvcResult result = mvc.perform(put("/api/v1/permissions/roles/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("permissions")).hasSize(2);
    }
}
