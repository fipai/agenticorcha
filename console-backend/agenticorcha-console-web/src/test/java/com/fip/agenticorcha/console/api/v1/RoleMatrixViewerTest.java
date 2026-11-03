package com.fip.agenticorcha.console.api.v1;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.api.v1.builder.agents.service.AgentService;
import com.fip.agenticorcha.console.api.v1.builder.Phase4BuilderTestSupport;
import com.fip.agenticorcha.console.api.v1.platform.settings.service.PlatformSettingService;
import com.fip.agenticorcha.console.api.v1.platform.users.service.UserService;
import com.fip.agenticorcha.console.api.v1.tasks.service.TaskService;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 角色矩阵回归 —— 契约 §4「统一角色和资源授权」把 {@code viewer} 定义为只读。
 *
 * <p>读端点此前写死 {@code hasAnyRole('member','admin','owner')}，而 07Account
 * 会给团队成员签发 {@code viewer}（访客）角色 → 这类用户进 Console 读任何
 * 页面都是 403。写端点必须继续挡在 member 之上。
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
                "agenticorcha.fip.api-token=test-internal-token",
                "agenticorcha.fip.connect-timeout-ms=1000",
                "agenticorcha.fip.read-timeout-ms=1000",
                "agenticorcha.auth.mock.enabled=true",
                "agenticorcha.auth.mock.default-user=alice",
                "agenticorcha.auth.mode=MOCK"
        })
@AutoConfigureMockMvc
@Import(Phase4BuilderTestSupport.class)
class RoleMatrixViewerTest {

    /** body 校验在 @PreAuthorize 之前执行，所以写操作必须给合法 body 才能走到鉴权。 */
    private static final String TASK_BODY = "{"
            + "\"name\":\"n\",\"goal\":\"g\",\"taskType\":\"t\",\"agentId\":\"a\","
            + "\"deliverableSpecs\":[{\"type\":\"report\",\"name\":\"d\",\"required\":true}]}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private TaskService taskService;

    @MockitoBean
    private AgentService agentService;

    @MockitoBean
    private PlatformSettingService platformSettingService;

    @MockitoBean
    private UserService userService;

    @DynamicPropertySource
    static void overrideFipBaseUrl(DynamicPropertyRegistry registry) {
        registry.add("agenticorcha.fip.agent-base-url", () -> "http://localhost:0");
        registry.add("agenticorcha.fip.unified-base-url", () -> "http://localhost:0");
        registry.add("agenticorcha.fip.directllm-base-url", () -> "http://localhost:0");
    }

    private static RequestPostProcessor asRole(String role) {
        UserPrincipal principal = new UserPrincipal(
                "u1", "u1", "default-tenant",
                Set.of(role), Set.of(), Set.of("agenticorcha"), "MOCK",
                "U1", "", "");
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, "MOCK", principal.authorities());
        return SecurityMockMvcRequestPostProcessors.authentication(auth);
    }

    private static RequestPostProcessor asViewer() {
        return asRole("viewer");
    }

    private void stubReads() {
        when(taskService.list(any(), any()))
                .thenReturn(PageResponse.of(List.of(), 0, 1, 20));
        when(agentService.listAgents(any(), any()))
                .thenReturn(PageResponse.of(List.of(), 0, 1, 20));
        when(platformSettingService.list(any(), anyString())).thenReturn(List.of());
        when(userService.list(any(), any()))
                .thenReturn(PageResponse.of(List.of(), 0, 1, 20));
    }

    @Test
    void viewerCanReadTaskList() throws Exception {
        stubReads();
        mvc.perform(get("/api/v1/tasks").with(asViewer()))
                .andExpect(status().isOk());
    }

    @Test
    void viewerCanReadAgentList() throws Exception {
        stubReads();
        mvc.perform(get("/api/v1/agents").with(asViewer()))
                .andExpect(status().isOk());
    }

    @Test
    void viewerCanReadPlatformSettings() throws Exception {
        stubReads();
        mvc.perform(get("/api/v1/platform/settings").param("category", "agent").with(asViewer()))
                .andExpect(status().isOk());
    }

    @Test
    void viewerCanReadUserList() throws Exception {
        stubReads();
        mvc.perform(get("/api/v1/users").with(asViewer()))
                .andExpect(status().isOk());
    }

    @Test
    void viewerCannotCreateTask() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/tasks")
                        .with(asViewer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(TASK_BODY))
                .andExpect(status().isForbidden())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("AUTH_FORBIDDEN");
    }

    @Test
    void viewerCannotCreateAgent() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/agents")
                        .with(asViewer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"a1\"}"))
                .andExpect(status().isForbidden())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("AUTH_FORBIDDEN");
    }

    @Test
    void viewerCannotSavePlatformSettings() throws Exception {
        MvcResult result = mvc.perform(put("/api/v1/platform/settings")
                        .param("category", "agent")
                        .with(asViewer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"key\":\"k\",\"enabled\":true}]}"))
                .andExpect(status().isForbidden())
                .andReturn();

        JsonNode body = mapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("errorCode").asText()).isEqualTo("AUTH_FORBIDDEN");
    }

    @Test
    void memberCanStillReadTaskList() throws Exception {
        stubReads();
        mvc.perform(get("/api/v1/tasks").with(asRole("member")))
                .andExpect(status().isOk());
    }
}
