package com.fip.agenticorcha.console.api.v1.builder.components;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.components.domain.ConsoleComponent;
import com.fip.agenticorcha.console.api.v1.builder.components.repo.ConsoleComponentRepository;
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
class ComponentControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private ConsoleComponentRepository repo;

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
    void listReturnsEmptyPageWhenNoComponents() throws Exception {
        when(repo.findByTenantIdOrderByUpdatedAtDesc(any())).thenReturn(List.of());

        MvcResult result = mvc.perform(get("/api/v1/components"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(0);
        assertThat(body.get("items")).isEmpty();
    }

    @Test
    void listReturnsComponentsForTenant() throws Exception {
        ConsoleComponent c = new ConsoleComponent();
        c.setId(UUID.randomUUID());
        c.setTenantId("default-tenant");
        c.setName("greet");
        c.setType("prompt");
        c.setCategory("general");
        c.setContent("hello {{name}}");
        c.setDescription("greeting prompt");
        c.setTags("[\"foo\",\"bar\"]");
        c.setPublished(false);
        c.setAuthor("alice");
        Instant now = Instant.now();
        c.setCreatedAt(now);
        c.setUpdatedAt(now);
        when(repo.findByTenantIdOrderByUpdatedAtDesc(any())).thenReturn(List.of(c));

        MvcResult result = mvc.perform(get("/api/v1/components"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        JsonNode item = body.get("items").get(0);
        assertThat(item.get("name").asText()).isEqualTo("greet");
        assertThat(item.get("type").asText()).isEqualTo("prompt");
        assertThat(item.get("tags")).hasSize(2);
    }

    @Test
    void getByIdReturns404WhenMissing() throws Exception {
        UUID id = UUID.randomUUID();
        when(repo.findByTenantIdAndId(any(), eq(id))).thenReturn(Optional.empty());

        MvcResult result = mvc.perform(get("/api/v1/components/" + id))
                .andExpect(status().isNotFound())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void createPersistsAndReturnsDto() throws Exception {
        when(repo.save(any(ConsoleComponent.class))).thenAnswer(inv -> inv.getArgument(0));

        String body = "{\"name\":\"new-prompt\",\"type\":\"prompt\",\"category\":\"chat\","
                + "\"content\":\"x\",\"description\":\"d\",\"tags\":[\"a\"],\"published\":true}";
        MvcResult result = mvc.perform(post("/api/v1/components")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("name").asText()).isEqualTo("new-prompt");
        assertThat(resp.get("type").asText()).isEqualTo("prompt");
        assertThat(resp.get("tags")).hasSize(1);
        assertThat(resp.get("published").asBoolean()).isTrue();
        assertThat(resp.get("id").asText()).isNotEmpty();
    }

    @Test
    void deleteReturns204() throws Exception {
        UUID id = UUID.randomUUID();
        ConsoleComponent c = new ConsoleComponent();
        c.setId(id);
        c.setTenantId("default-tenant");
        c.setName("to-delete");
        c.setType("prompt");
        when(repo.findByTenantIdAndId(any(), eq(id))).thenReturn(Optional.of(c));

        mvc.perform(delete("/api/v1/components/" + id))
                .andExpect(status().isNoContent());
    }
}