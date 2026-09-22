package com.fip.agenticorcha.console.api.v1.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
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

import static org.assertj.core.api.Assertions.assertThat;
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
class OptimizationControllerWireMockTest {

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
        registry.add("agenticorcha.fip.agent-base-url", () -> "http://localhost:0");
        registry.add("agenticorcha.fip.unified-base-url", () -> "http://localhost:0");
        registry.add("agenticorcha.fip.directllm-base-url", () -> "http://localhost:0");
    }

    @BeforeEach
    void resetStubs() {
        assertThat(authModeResolver.currentMode().name()).isEqualTo("MOCK");
    }

    @Test
    void optimizeReturnsStubFeedback() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/runtime/optimize"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("totalFeedback").asLong()).isPositive();
        assertThat(body.get("avgRating").asDouble()).isBetween(0.0, 5.0);
        assertThat(body.get("retryRate").asDouble()).isBetween(0.0, 1.0);
        assertThat(body.get("avgLatencyMs").asLong()).isPositive();
        assertThat(body.get("p95LatencyMs").asLong()).isPositive();
    }

    @Test
    void optimizeReturnsSevenDayTimeseries() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/runtime/optimize"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("timeseries")).hasSize(7);
        for (JsonNode bucket : body.get("timeseries")) {
            assertThat(bucket.get("timestamp").asText()).isNotEmpty();
            assertThat(bucket.get("tokens").asLong()).isZero();
        }
    }

    @Test
    void optimizeReturnsPerAgentRatings() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/runtime/optimize"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        JsonNode ratings = body.get("ratingByAgent");
        assertThat(ratings.size()).isGreaterThanOrEqualTo(2);
        assertThat(ratings.has("alpha")).isTrue();
        assertThat(ratings.has("beta")).isTrue();
    }
}