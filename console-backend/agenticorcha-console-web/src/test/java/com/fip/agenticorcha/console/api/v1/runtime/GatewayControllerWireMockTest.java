package com.fip.agenticorcha.console.api.v1.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.api.v1.runtime.gateway.dto.GatewayChannelDto;
import com.fip.agenticorcha.console.api.v1.runtime.gateway.service.GatewayChannelProvider;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
class GatewayControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private GatewayChannelProvider provider;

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
    void statusReturnsStubChannels() throws Exception {
        when(provider.listChannels()).thenReturn(List.of(
                new GatewayChannelDto("openai", "openai", "https://x", 1000, 0, 0L, 0.0),
                new GatewayChannelDto("anthropic", "anthropic", "https://y", 500, 0, 0L, 0.0)
        ));

        MvcResult result = mvc.perform(get("/api/v1/runtime/gateway"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("channels")).hasSize(2);
        assertThat(body.get("channels").get(0).get("id").asText()).isEqualTo("openai");
        assertThat(body.get("totalRequests").asLong()).isZero();
        assertThat(body.get("cacheHitRate").asDouble()).isZero();
    }

    @Test
    void setRateLimitUpdatesChannel() throws Exception {
        when(provider.setRateLimit(eq("openai"), any(Integer.class))).thenReturn(true);
        when(provider.listChannels()).thenReturn(List.of(
                new GatewayChannelDto("openai", "openai", "https://x", 2000, 0, 0L, 0.0)
        ));

        MvcResult result = mvc.perform(put("/api/v1/runtime/gateway/openai/limit")
                        .param("rateLimitRpm", "2000"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("id").asText()).isEqualTo("openai");
        assertThat(body.get("rateLimitRpm").asInt()).isEqualTo(2000);
    }

    @Test
    void setRateLimitReturns404WhenProviderRejects() throws Exception {
        when(provider.setRateLimit(eq("ghost"), any(Integer.class))).thenReturn(false);

        mvc.perform(put("/api/v1/runtime/gateway/ghost/limit")
                        .param("rateLimitRpm", "1000"))
                .andExpect(status().isNotFound());
    }

    @Test
    void setRateLimitValidatesNegativeValue() throws Exception {
        mvc.perform(put("/api/v1/runtime/gateway/openai/limit")
                        .param("rateLimitRpm", "-1"))
                .andExpect(status().isBadRequest());
    }
}