package com.fip.agenticorcha.console.api.v1.platform.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.api.v1.platform.audit.service.AuditExportService;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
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
class AuditExportControllerWireMockTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AuthModeResolver authModeResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private AuditExportService auditExportService;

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
     * Stub the service so it writes the supplied payload into the
     * response stream. We bypass the real JDBC path so the test does not
     * require a PG connection.
     */
    private void stubWrite(String payload) throws java.io.IOException {
        doAnswer(inv -> {
            OutputStream out = inv.getArgument(0);
            out.write(payload.getBytes(StandardCharsets.UTF_8));
            out.flush();
            return null;
        }).when(auditExportService).writeCsv(any(OutputStream.class), any());
        doAnswer(inv -> {
            OutputStream out = inv.getArgument(0);
            out.write(payload.getBytes(StandardCharsets.UTF_8));
            out.flush();
            return null;
        }).when(auditExportService).writeJson(any(OutputStream.class), any());
    }

    @Test
    void csvReturnsTextCsvContentType() throws Exception {
        stubWrite("id,timestamp\r\n1,2026-08-30T00:00:00Z\r\n");

        MvcResult result = mvc.perform(get("/api/v1/audit/export").param("format", "csv"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getContentType()).startsWith("text/csv");
        assertThat(result.getResponse().getContentAsString()).contains("id,timestamp");
        verify(auditExportService).writeCsv(any(OutputStream.class), any(UserPrincipal.class));
    }

    @Test
    void jsonReturnsApplicationJsonContentType() throws Exception {
        stubWrite("[{\"id\":\"1\"}]");

        MvcResult result = mvc.perform(get("/api/v1/audit/export").param("format", "json"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getContentType()).startsWith("application/json");
        assertThat(result.getResponse().getContentAsString()).contains("\"id\":\"1\"");
        verify(auditExportService).writeJson(any(OutputStream.class), any(UserPrincipal.class));
    }

    @Test
    void defaultFormatIsCsv() throws Exception {
        stubWrite("id\r\n1\r\n");

        MvcResult result = mvc.perform(get("/api/v1/audit/export"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getContentType()).startsWith("text/csv");
        verify(auditExportService).writeCsv(any(OutputStream.class), any());
    }

    @Test
    void invalidFormatReturns400() throws Exception {
        mvc.perform(get("/api/v1/audit/export").param("format", "xml"))
                .andExpect(status().isBadRequest());
    }

    /**
     * The export must be served by a single dispatch. A
     * {@code StreamingResponseBody} would trigger an ASYNC dispatch,
     * where Spring Security re-authorizes with an empty
     * SecurityContext and denies the already-committed response.
     */
    @Test
    void exportIsServedWithoutAsyncDispatch() throws Exception {
        stubWrite("id\r\n1\r\n");

        MvcResult result = mvc.perform(get("/api/v1/audit/export").param("format", "csv"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getRequest().isAsyncStarted()).isFalse();
        assertThat(result.getResponse().getHeader("X-Stream-Fetch-Size")).isEqualTo("200");
    }

    @Test
    void streamBodyReceivesPrincipalTenantId() throws Exception {
        // Capture the UserPrincipal passed to the service
        org.mockito.ArgumentCaptor<UserPrincipal> captor =
                org.mockito.ArgumentCaptor.forClass(UserPrincipal.class);
        doAnswer(inv -> {
            OutputStream out = inv.getArgument(0);
            out.write("id\r\n1\r\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            return null;
        }).when(auditExportService).writeCsv(any(OutputStream.class), captor.capture());

        mvc.perform(get("/api/v1/audit/export").param("format", "csv"))
                .andExpect(status().isOk());

        assertThat(captor.getValue()).isNotNull();
        assertThat(captor.getValue().tenantId()).isEqualTo("default-tenant");
    }
}
