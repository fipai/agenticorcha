package com.fip.agenticorcha.console.api.v1.dashboard.analytics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.api.v1.dashboard.analytics.service.FipAnalyticsClient;
import com.fip.agenticorcha.console.api.v1.dashboard.dto.DailyCount;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import com.fip.agenticorcha.console.common.datasource.DataSource;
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

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
class AnalyticsControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private FipAnalyticsClient fipAnalyticsClient;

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

    private FipAnalyticsClient.AnalyticsSnapshot stubSnapshot() {
        return new FipAnalyticsClient.AnalyticsSnapshot(
                37L, null, null, 1_284L,
                List.of(new DailyCount(LocalDate.of(2026, 11, 2), 41L)),
                DataSource.REAL
        );
    }

    @Test
    void analyticsReturnsSnapshotFromFipClient() throws Exception {
        when(fipAnalyticsClient.snapshot(any())).thenReturn(stubSnapshot());

        MvcResult result = mvc.perform(get("/api/v1/dashboard/analytics"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("dau").asLong()).isEqualTo(37L);
        assertThat(body.get("totalInvocations").asLong()).isEqualTo(1_284L);
        assertThat(body.get("dataSource").asText()).isEqualTo("REAL");
        assertThat(body.get("timeseries").get(0).get("date").asText()).isEqualTo("2026-11-02");
        assertThat(body.get("timeseries").get(0).get("count").asLong()).isEqualTo(41L);
    }

    /**
     * 留存率 / 转化率没有数据源 —— 必须是 JSON null（前端渲染「未接入」），
     * 绝不能是 0 也不能是常量。
     */
    @Test
    void analyticsUnwiredMetricsSerializeAsNull() throws Exception {
        when(fipAnalyticsClient.snapshot(any())).thenReturn(stubSnapshot());

        MvcResult result = mvc.perform(get("/api/v1/dashboard/analytics"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("retentionRate7d").isNull()).isTrue();
        assertThat(body.get("conversionRate").isNull()).isTrue();
    }

    /**
     * 上游不可用时整块降级 —— 数值全 null + dataSource=UNAVAILABLE。
     */
    @Test
    void analyticsDegradesToUnavailableWhenSnapshotHasNoSource() throws Exception {
        when(fipAnalyticsClient.snapshot(any())).thenReturn(
                new FipAnalyticsClient.AnalyticsSnapshot(
                        null, null, null, null, List.of(), DataSource.UNAVAILABLE));

        MvcResult result = mvc.perform(get("/api/v1/dashboard/analytics"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("dataSource").asText()).isEqualTo("UNAVAILABLE");
        assertThat(body.get("dau").isNull()).isTrue();
        assertThat(body.get("totalInvocations").isNull()).isTrue();
    }

    @Test
    void analyticsPassesUserPrincipalToFipClient() throws Exception {
        when(fipAnalyticsClient.snapshot(any())).thenReturn(stubSnapshot());

        mvc.perform(get("/api/v1/dashboard/analytics"))
                .andExpect(status().isOk());

        org.mockito.ArgumentCaptor<com.fip.agenticorcha.console.common.principal.UserPrincipal> captor =
                org.mockito.ArgumentCaptor.forClass(
                        com.fip.agenticorcha.console.common.principal.UserPrincipal.class);
        org.mockito.Mockito.verify(fipAnalyticsClient).snapshot(captor.capture());
        assertThat(captor.getValue()).isNotNull();
        assertThat(captor.getValue().tenantId()).isEqualTo("default-tenant");
    }
}
