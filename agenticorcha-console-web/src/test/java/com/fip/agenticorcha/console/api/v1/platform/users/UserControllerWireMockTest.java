package com.fip.agenticorcha.console.api.v1.platform.users;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.api.v1.platform.users.domain.PlatformUser;
import com.fip.agenticorcha.console.api.v1.platform.users.repo.PlatformUserRepository;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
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
class UserControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @org.springframework.beans.factory.annotation.Autowired
    private PlatformUserRepository repo;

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

    private PlatformUser sampleUser(String username) {
        PlatformUser u = new PlatformUser();
        u.setId(UUID.randomUUID());
        u.setTenantId("default-tenant");
        u.setUsername(username);
        u.setEmail(username + "@example.com");
        u.setRoles("[\"admin\"]");
        u.setStatus("active");
        u.setCreatedAt(Instant.parse("2026-08-30T10:00:00Z"));
        return u;
    }

    @Test
    void listReturnsUsersForTenant() throws Exception {
        when(repo.findByTenantIdOrderByCreatedAtDesc(eq("default-tenant")))
                .thenReturn(List.of(sampleUser("alice"), sampleUser("bob")));

        MvcResult result = mvc.perform(get("/api/v1/users"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(2);
        assertThat(body.get("items")).hasSize(2);
    }

    @Test
    void getByIdReturnsUser() throws Exception {
        UUID id = UUID.randomUUID();
        PlatformUser u = sampleUser("alice");
        u.setId(id);
        when(repo.findByTenantIdAndId(eq("default-tenant"), eq(id))).thenReturn(Optional.of(u));

        MvcResult result = mvc.perform(get("/api/v1/users/" + id))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("username").asText()).isEqualTo("alice");
        assertThat(body.get("roles")).hasSize(1);
        assertThat(body.get("roles").get(0).asText()).isEqualTo("admin");
    }

    @Test
    void getByIdReturns404WhenMissing() throws Exception {
        UUID id = UUID.randomUUID();
        when(repo.findByTenantIdAndId(any(), eq(id))).thenReturn(Optional.empty());

        MvcResult result = mvc.perform(get("/api/v1/users/" + id))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void createPersistsAndReturnsDto() throws Exception {
        when(repo.save(any(PlatformUser.class))).thenAnswer(inv -> inv.getArgument(0));

        String body = "{\"username\":\"carol\",\"email\":\"c@x.com\","
                + "\"roles\":[\"admin\",\"member\"],\"status\":\"active\"}";
        MvcResult result = mvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("username").asText()).isEqualTo("carol");
        assertThat(resp.get("roles")).hasSize(2);
        assertThat(resp.get("id").asText()).isNotEmpty();
    }

    @Test
    void deleteReturns204() throws Exception {
        UUID id = UUID.randomUUID();
        PlatformUser u = sampleUser("carol");
        u.setId(id);
        when(repo.findByTenantIdAndId(eq("default-tenant"), eq(id))).thenReturn(Optional.of(u));

        mvc.perform(delete("/api/v1/users/" + id))
                .andExpect(status().isNoContent());
    }

    @Test
    void updateModifiesFields() throws Exception {
        UUID id = UUID.randomUUID();
        PlatformUser u = sampleUser("carol");
        u.setId(id);
        when(repo.findByTenantIdAndId(eq("default-tenant"), eq(id))).thenReturn(Optional.of(u));
        when(repo.save(any(PlatformUser.class))).thenAnswer(inv -> inv.getArgument(0));

        String body = "{\"username\":\"carol\",\"email\":\"new@x.com\","
                + "\"status\":\"disabled\",\"roles\":[\"member\"]}";
        MvcResult result = mvc.perform(put("/api/v1/users/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("status").asText()).isEqualTo("disabled");
        assertThat(resp.get("email").asText()).isEqualTo("new@x.com");
    }
}
