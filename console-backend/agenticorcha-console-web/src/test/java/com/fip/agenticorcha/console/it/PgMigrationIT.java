package com.fip.agenticorcha.console.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fip.agenticorcha.it.pg.RepositoryITApp;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.List;

/**
 * Flyway 全量迁移在真实 PostgreSQL 上的验证。
 *
 * <p>数据源：给了 {@code SPRING_DATASOURCE_URL} 就用外部库（本机 postgres 即可），
 * 否则起一个 testcontainers 容器；两者都没有时整类跳过，不让「没 Docker」变成红灯。
 *
 * <p>CI 标准命令：
 * <pre>
 *   ./gradlew :agenticorcha-console-web:integrationTest                       # 有 Docker 时跑
 *   ./gradlew :agenticorcha-console-web:integrationTest -Dskip.docker.tests=true  # 沙箱环境跳过
 * </pre>
 *
 * <p><b>为什么用 {@code RepositoryITApp} 而不是默认的主类。</b>
 * 测试上下文里 JPA 仓库被注册了两次（同一个接口、同一个 registrar），
 * 第二次注册撞上 Spring 默认禁止覆盖的检查（{@code BeanDefinitionOverrideException}）。
 * 主类跑的那份组件扫描会把整套应用上下文拉进来，问题必现；这里只挂 JPA 一层，
 * 生产跑的是同一个 main 类，不受影响。
 */
@SpringBootTest(classes = RepositoryITApp.class, properties = {
        "spring.main.allow-bean-definition-overriding=true"
})
@ActiveProfiles("test")
@DisabledIfSystemProperty(
    named = "skip.docker.tests",
    matches = "true",
    disabledReason = "Testcontainers IT skipped via -Dskip.docker.tests=true (Docker daemon unavailable)"
)
class PgMigrationIT {

    private static final String EXTERNAL_URL = System.getenv("SPRING_DATASOURCE_URL");
    private static final String EXTERNAL_USER = envOr("SPRING_DATASOURCE_USERNAME", "test");
    private static final String EXTERNAL_PASSWORD = envOr("SPRING_DATASOURCE_PASSWORD", "test");
    private static final PostgreSQLContainer<?> POSTGRES = startContainer();

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> EXTERNAL_URL != null ? EXTERNAL_URL : POSTGRES.getJdbcUrl());
        registry.add("spring.datasource.username", () -> EXTERNAL_URL != null ? EXTERNAL_USER : "test");
        registry.add("spring.datasource.password", () -> EXTERNAL_URL != null ? EXTERNAL_PASSWORD : "test");
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    }

    @BeforeEach
    void requireDatabase() {
        assumeTrue(EXTERNAL_URL != null || POSTGRES != null,
                "需要 SPRING_DATASOURCE_URL 或可用的 Docker");
    }

    @Test
    void flyway_migrates_three_core_tables() {
        Long tenantsCount = jdbc.queryForObject(
            "SELECT count(*) FROM information_schema.tables WHERE table_name = 'tenants'",
            Long.class);
        Long usersCount = jdbc.queryForObject(
            "SELECT count(*) FROM information_schema.tables WHERE table_name = 'users'",
            Long.class);
        Long auditCount = jdbc.queryForObject(
            "SELECT count(*) FROM information_schema.tables WHERE table_name = 'audit_logs'",
            Long.class);

        assertThat(tenantsCount).isEqualTo(1L);
        assertThat(usersCount).isEqualTo(1L);
        assertThat(auditCount).isEqualTo(1L);
    }

    /**
     * 空库从 V1 一路迁到 V12，中间没有一次失败。
     *
     * <p>V4 里有一段把 legacy {@code audit_logs} 改名再重建的 {@code DO $ ... $} 块 ——
     * 它是「空库迁移断在这里」的历史坑。V12 又给 task_center 加了审批门禁的列与索引，
     * 两段都得一次跑通，所以这里逐条核对 history 表。
     */
    @Test
    void flyway_applies_every_migration_without_failure() {
        List<String> versions = jdbc.queryForList(
                "select version from flyway_schema_history where success = true order by installed_rank",
                String.class);
        assertThat(versions).contains("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");

        Integer failed = jdbc.queryForObject(
                "select count(*) from flyway_schema_history where success = false", Integer.class);
        assertThat(failed).isZero();
    }

    /**
     * V12（审批门禁）的列与索引。
     *
     * <p>这些列是「产出物扣住」这条语义的地基：run 上记租户 UUID 与审批单号，
     * task 上记是否需要审批。少一列，审批闭环就断在半路。
     */
    @Test
    void v12_adds_approval_gate_columns_and_index() {
        List<String> runCols = jdbc.queryForList(
                "select column_name from information_schema.columns where table_name = 'task_runs' "
                        + "and column_name in ('tenant_uuid','approval_decision_id','approval_case_id',"
                        + "'approval_submitted_at')",
                String.class);
        assertThat(runCols).containsExactlyInAnyOrder("tenant_uuid", "approval_decision_id",
                "approval_case_id", "approval_submitted_at");

        List<String> taskCols = jdbc.queryForList(
                "select column_name from information_schema.columns where table_name = 'task_definitions' "
                        + "and column_name in ('requires_approval','tenant_uuid')",
                String.class);
        assertThat(taskCols).containsExactlyInAnyOrder("requires_approval", "tenant_uuid");

        Integer idx = jdbc.queryForObject(
                "select count(*) from pg_indexes where indexname = 'idx_task_runs_waiting_approval'",
                Integer.class);
        assertThat(idx).isEqualTo(1);
    }

    @AfterAll
    static void stopContainer() {
        if (POSTGRES != null) {
            POSTGRES.stop();
        }
    }

    private static PostgreSQLContainer<?> startContainer() {
        if (EXTERNAL_URL != null || !DockerClientFactory.instance().isDockerAvailable()) {
            return null;
        }
        PostgreSQLContainer<?> container = new PostgreSQLContainer<>("postgres:16-alpine")
                .withDatabaseName("agenticorcha_console_test")
                .withUsername("test")
                .withPassword("test");
        container.start();
        return container;
    }

    private static String envOr(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
