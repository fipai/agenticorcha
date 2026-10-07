package com.fip.agenticorcha.console.api.v1.platform.tenants;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.api.v1.platform.tenants.domain.PlatformTenant;
import com.fip.agenticorcha.console.api.v1.platform.tenants.repo.PlatformTenantRepository;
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
class TenantControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @org.springframework.beans.factory.annotation.Autowired
    private PlatformTenantRepository repo;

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

    /**
     * Build a RequestPostProcessor that injects a {@link UserPrincipal}
     * with the owner role — required for POST/DELETE on /api/v1/tenants
     * (PHASE6-PLAN §2.4). Use with {@code .with(asOwner())} on the
     * MockMvc request. The default mock user has only admin, which is
     * fine for GET/PUT.
     */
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

    private PlatformTenant sampleTenant(String name) {
        PlatformTenant t = new PlatformTenant();
        t.setId(UUID.randomUUID());
        t.setName(name);
        t.setSubscriptionTier("free");
        t.setAgentLimit(10);
        t.setTokenQuotaPerMonth(1_000_000L);
        t.setTokenUsed(0);
        t.setDeleted(false);
        t.setCreatedAt(Instant.parse("2026-08-30T10:00:00Z"));
        return t;
    }

    @Test
    void listReturnsActiveTenantsByDefault() throws Exception {
        when(repo.findByDeletedFalseOrderByCreatedAtDesc())
                .thenReturn(List.of(sampleTenant("acme"), sampleTenant("globex")));

        MvcResult result = mvc.perform(get("/api/v1/tenants"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(2);
        assertThat(body.get("items")).hasSize(2);
    }

    @Test
    void getByIdReturnsTenant() throws Exception {
        UUID id = UUID.randomUUID();
        PlatformTenant t = sampleTenant("acme");
        t.setId(id);
        when(repo.findById(id)).thenReturn(Optional.of(t));

        MvcResult result = mvc.perform(get("/api/v1/tenants/" + id))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("name").asText()).isEqualTo("acme");
        assertThat(body.get("subscriptionTier").asText()).isEqualTo("free");
    }

    @Test
    void getByIdReturns404WhenSoftDeleted() throws Exception {
        UUID id = UUID.randomUUID();
        PlatformTenant t = sampleTenant("acme");
        t.setId(id);
        t.setDeleted(true);
        t.setDeletedAt(Instant.now());
        when(repo.findById(id)).thenReturn(Optional.of(t));

        MvcResult result = mvc.perform(get("/api/v1/tenants/" + id))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void createPersistsAndReturnsDto() throws Exception {
        when(repo.save(any(PlatformTenant.class))).thenAnswer(inv -> inv.getArgument(0));

        String body = "{\"name\":\"initech\",\"subscriptionTier\":\"pro\",\"agentLimit\":50,\"tokenQuotaPerMonth\":5000000}";
        MvcResult result = mvc.perform(post("/api/v1/tenants")
                        .with(asOwner())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("name").asText()).isEqualTo("initech");
        assertThat(resp.get("subscriptionTier").asText()).isEqualTo("pro");
        assertThat(resp.get("agentLimit").asInt()).isEqualTo(50);
        assertThat(resp.get("deleted").asBoolean()).isFalse();
    }

    @Test
    void deleteSoftDeletes() throws Exception {
        UUID id = UUID.randomUUID();
        PlatformTenant t = sampleTenant("acme");
        t.setId(id);
        when(repo.findById(id)).thenReturn(Optional.of(t));
        when(repo.save(any(PlatformTenant.class))).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(delete("/api/v1/tenants/" + id).with(asOwner()))
                .andExpect(status().isNoContent());

        org.mockito.Mockito.verify(repo).save(org.mockito.ArgumentMatchers.argThat(
                (PlatformTenant saved) -> saved.isDeleted() && saved.getDeletedAt() != null));
    }

    @Test
    void updateModifiesFields() throws Exception {
        UUID id = UUID.randomUUID();
        PlatformTenant t = sampleTenant("acme");
        t.setId(id);
        when(repo.findById(id)).thenReturn(Optional.of(t));
        when(repo.save(any(PlatformTenant.class))).thenAnswer(inv -> inv.getArgument(0));

        String body = "{\"name\":\"acme-renamed\",\"subscriptionTier\":\"enterprise\",\"agentLimit\":100,\"tokenQuotaPerMonth\":10000000}";
        MvcResult result = mvc.perform(put("/api/v1/tenants/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("name").asText()).isEqualTo("acme-renamed");
        assertThat(resp.get("subscriptionTier").asText()).isEqualTo("enterprise");
    }
}
