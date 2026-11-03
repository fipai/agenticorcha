package com.fip.agenticorcha.console.api.v1.builder;

import com.fip.agenticorcha.console.api.v1.builder.components.repo.ConsoleComponentRepository;
import com.fip.agenticorcha.console.api.v1.builder.workflows.repo.ConsoleWorkflowRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.BusinessDeliverableRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.DeliverableSpecRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskDefinitionRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.repo.TaskStepRunRepository;
import com.fip.agenticorcha.console.api.v1.tasks.service.TaskExecutionPort;
import com.fip.agenticorcha.console.api.v1.platform.audit.repo.AuditLogRepository;
import com.fip.agenticorcha.console.api.v1.platform.permissions.repo.PlatformRoleRepository;
import com.fip.agenticorcha.console.api.v1.platform.settings.repo.PlatformSettingRepository;
import com.fip.agenticorcha.console.api.v1.platform.tenants.repo.PlatformTenantRepository;
import com.fip.agenticorcha.console.api.v1.platform.users.repo.PlatformUserRepository;
import com.fip.agenticorcha.console.api.v1.runtime.logs.repo.RuntimeLogRepository;
import com.fip.agenticorcha.console.api.v1.runtime.versions.repo.RuntimeVersionRepository;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Shared {@link TestConfiguration} that mocks the self-managed
 * dependencies so the {@code @SpringBootTest}-based controller tests
 * don't need a real PostgreSQL DataSource or chat-service scheduler.
 *
 * <p>Import this class into every Phase 4/5/6 controller test:
 * <pre>{@code
 *   @Import(Phase4BuilderTestSupport.class)
 * }</pre>
 *
 * <p>Why: the {@code ApiV1ControllerTestApp} component-scans the whole
 * {@code api.v1.builder} / {@code api.v1.runtime} / {@code api.v1.platform}
 * tree. Without these mocks, the {@code ComponentController},
 * {@code WorkflowController},
 * {@code RuntimeLogController}, {@code RuntimeVersionController},
 * {@code UserController}, {@code TenantController},
 * {@code PermissionController}, {@code AuditController} beans fail to
 * initialize when JPA / chat-service are excluded.
 *
 * <p>Phase 6 extends the support with 5 additional platform repository
 * mocks (RuntimeVersion, PlatformUser, PlatformTenant, PlatformRole,
 * AuditLog). The {@code AuditExportService} is also mocked in tests
 * that touch the export endpoint (see
 * {@code AuditExportControllerWireMockTest}).
 *
 * <p><b>Why this class still uses {@code @MockBean}:</b> the new
 * {@code @MockitoBean} API (Spring Boot 3.4+) relies on
 * {@code BeanOverrideContextCustomizer} scanning test-class metadata.
 * When the override is declared on a {@link TestConfiguration} that
 * is brought in via {@code @Import}, the override context doesn't
 * reliably fire (verified: 139 test failures with @MockitoBean here,
 * 0 with @MockBean). Individual test classes have already been
 * migrated to {@code @MockitoBean}; this support class is the
 * known-good exception. Revisit on Boot 4.0 once the
 * BeanOverrideContextCustomizer handles imported
 * {@code @TestConfiguration}s.
 */
@TestConfiguration
public class Phase4BuilderTestSupport {

    @MockBean
    private ConsoleComponentRepository consoleComponentRepository;

    @MockBean
    private ConsoleWorkflowRepository consoleWorkflowRepository;

    @MockBean
    private TaskDefinitionRepository taskDefinitionRepository;

    @MockBean
    private TaskRunRepository taskRunRepository;

    @MockBean
    private TaskStepRunRepository taskStepRunRepository;

    @MockBean
    private DeliverableSpecRepository deliverableSpecRepository;

    @MockBean
    private BusinessDeliverableRepository businessDeliverableRepository;

    @MockBean
    private TaskExecutionPort taskExecutionPort;

    @MockBean
    private RuntimeLogRepository runtimeLogRepository;

    @MockBean
    private RuntimeVersionRepository runtimeVersionRepository;

    @MockBean
    private PlatformUserRepository platformUserRepository;

    @MockBean
    private PlatformTenantRepository platformTenantRepository;

    @MockBean
    private PlatformRoleRepository platformRoleRepository;

    @MockBean
    private AuditLogRepository auditLogRepository;

    /**
     * {@code PlatformSettingController} 之前挂着 {@code @ConditionalOnBean(PlatformSettingRepository.class)}，
     * 而该条件在被组件扫描的 bean 上求值时机早于 repository 的 bean 定义 → 控制器从未注册
     * → 生产上 {@code GET /api/v1/platform/settings} 404。条件已删除，测试侧改成直接 mock
     * repository（测试上下文排除了 JPA）。
     */
    @MockBean
    private PlatformSettingRepository platformSettingRepository;

    /**
     * {@link AuditExportService} is constructed with
     * {@code @Autowired(required=false)} for its {@link JdbcTemplate} so
     * it boots without one — but the export test mocks the entire
     * service, so a JdbcTemplate bean is otherwise unused. We still
     * declare it here so Spring finds a wiring target if a future test
     * re-uses the real service implementation against an in-memory
     * H2/HSQL datasource.
     */
    @MockBean
    private JdbcTemplate jdbcTemplate;
}
