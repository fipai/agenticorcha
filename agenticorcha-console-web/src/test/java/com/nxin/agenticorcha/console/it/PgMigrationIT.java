package com.nxin.agenticorcha.console.it;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Flyway V1__init.sql 在真实 PostgreSQL 上的 migration 验证。
 *
 * <p>若本地/CI 无 Docker daemon，通过 Gradle 启动参数传入
 * {@code -Dskip.docker.tests=true} 即可优雅跳过整个类。无需在静态初始化里探测
 * Docker 可用性 — Testcontainers 失败一次后会在 JVM 内全局缓存
 * {@code DockerClientProviderStrategy} 失败状态，污染后续调用。
 *
 * <p>CI 标准命令：
 * <pre>
 *   ./gradlew :agenticorcha-console-web:test                          # 有 Docker 时跑
 *   ./gradlew :agenticorcha-console-web:test -Dskip.docker.tests=true  # 沙箱环境跳过
 * </pre>
 */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
@DisabledIfSystemProperty(
    named = "skip.docker.tests",
    matches = "true",
    disabledReason = "Testcontainers IT skipped via -Dskip.docker.tests=true (Docker daemon unavailable)"
)
class PgMigrationIT {

    @Container
    @SuppressWarnings("resource")
    static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("agenticorcha_console_test")
            .withUsername("test")
            .withPassword("test");

    @Autowired
    private JdbcTemplate jdbc;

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
}
