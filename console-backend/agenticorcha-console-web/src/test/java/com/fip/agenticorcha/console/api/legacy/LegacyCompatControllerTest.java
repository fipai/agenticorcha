package com.fip.agenticorcha.console.api.legacy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.ApiV1ControllerTestApp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WireMock-free tests for the dev-only legacy compatibility stubs.
 *
 * <p>These endpoints must respond with the ruoyi envelope
 * ({@code {code:0, msg, data}}) so {@code src/permission.js} can resolve
 * its router guard without redirecting to CAS. The shapes here are
 * asserted to match what the frontend's {@code request.js} interceptor
 * and {@code permission.js#generateRoutes} consume.
 */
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
                "agenticorcha.auth.mock.enabled=true",
                "agenticorcha.auth.mock.default-user=alice",
                "agenticorcha.auth.mode=MOCK"
        })
@Import(com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport.class)
@AutoConfigureMockMvc
@TestPropertySource(properties = "agenticorcha.fip.connect-timeout-ms=1000")
class LegacyCompatControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void loginReturnsZeroCodeWithTopLevelToken() throws Exception {
        String body = "{\"username\":\"alice\",\"password\":\"x\",\"code\":\"0000\",\"uuid\":\"u\"}";
        MvcResult result = mvc.perform(post("/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("code").asInt()).isEqualTo(0);
        assertThat(resp.get("msg").asText()).isEqualTo("操作成功");
        assertThat(resp.get("token").asText()).startsWith("mock-alice-");
        assertThat(resp.get("userId").asInt()).isEqualTo(1);
    }

    @Test
    void loginDefaultsUsernameWhenBodyMissing() throws Exception {
        MvcResult result = mvc.perform(post("/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("code").asInt()).isEqualTo(0);
        assertThat(resp.get("token").asText()).startsWith("mock-dev_admin-");
    }

    @Test
    void loginAcceptsNullBody() throws Exception {
        MvcResult result = mvc.perform(post("/login")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("code").asInt()).isEqualTo(0);
        assertThat(resp.get("token").asText()).startsWith("mock-");
    }

    @Test
    void getRoutersReturnsZeroCodeWithEmptyList() throws Exception {
        MvcResult result = mvc.perform(get("/getRouters"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("code").asInt()).isEqualTo(0);
        assertThat(resp.get("data").isArray()).isTrue();
        assertThat(resp.get("data")).isEmpty();
    }

    @Test
    void permissionListCheckReturnsMenusAndPermissions() throws Exception {
        MvcResult result = mvc.perform(get("/api/admin/v1/permission/list/check")
                        .param("platformId", "1"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode resp = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(resp.get("code").asInt()).isEqualTo(0);
        JsonNode data = resp.get("data");
        assertThat(data.get("menus").isArray()).isTrue();
        assertThat(data.get("menus")).isEmpty();
        assertThat(data.get("permissions").isArray()).isTrue();
        assertThat(data.get("permissions").get(0).asText()).isEqualTo("*:*:*");
    }

    @Test
    void legacyEndpointsArePublicWithoutJwt() throws Exception {
        org.mockito.Mockito.reset(jwtDecoder);
        // No Authorization header. JwtAuthFilter must skip these paths
        // because SecurityConfig PUBLIC_PATHS includes them.
        mvc.perform(get("/api/admin/v1/permission/list/check"))
                .andExpect(status().isOk());
        mvc.perform(get("/getRouters"))
                .andExpect(status().isOk());
        mvc.perform(post("/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
    }
}
