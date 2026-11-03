package com.fip.agenticorcha.it.pg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableListItemDto;
import com.fip.agenticorcha.console.api.v1.tasks.repo.BusinessDeliverableRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.Query;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.UUID;

/**
 * 交付物检索在真实 PostgreSQL 上的行为。
 *
 * <p><b>曾经的生产 500。</b>查询写成 {@code lower(d.name) like lower(concat('%', :keyword, '%'))}。
 * Hibernate 6 从 concat 里反推不出 {@code :keyword} 的 JDBC 类型，在生产库（PG 18.3）上把它
 * 绑成 {@code JAVA_OBJECT}；驱动只能把这种参数以 unspecified OID 发出去，PG 18 把它解析成
 * bytea，于是 {@code '%' || bytea} 仍是 bytea，{@code lower(bytea)} 报
 * "function lower(bytea) does not exist" —— 交付物列表页必然 500。
 *
 * <p><b>为什么本地 PG 16 复现不了。</b>同一份字节码在 PG 16.15 上，Hibernate 反而能推出
 * VARCHAR，绑定类型正常。也就是说这个 bug 只在 PG 18 上出现，光靠行为断言守不住，
 * 所以另有一条 {@code keyword_parameter_type_is_pinned_in_jpql} 断言把类型钉在 JPQL 里。
 *
 * <p>数据源：给了 {@code SPRING_DATASOURCE_URL} 就用外部库（本机 postgres 即可），
 * 否则起一个 testcontainers 容器；两者都没有时整类跳过，不让"没 Docker"变成红灯。
 */
@SpringBootTest(classes = RepositoryITApp.class, properties = {
        // 测试上下文里 JPA 仓库被注册了两次（同一个接口、同一个 registrar），
        // 第二次注册撞上 Spring 默认禁止覆盖的检查。生产跑的是同一个 main 类，不受影响。
        "spring.main.allow-bean-definition-overriding=true",
        // Flyway 全量迁移在空库上会卡在 V4（legacy audit_logs 没有 timestamp 列，
        // 建索引时报 column "timestamp" does not exist），这里只建本测试要用的三张表。
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=none"
})
@ActiveProfiles("test")
class BusinessDeliverableRepositoryIT {

    private static final String TENANT = "tenant-it";

    private static final String EXTERNAL_URL = System.getenv("SPRING_DATASOURCE_URL");
    private static final String EXTERNAL_USER = envOr("SPRING_DATASOURCE_USERNAME", "test");
    private static final String EXTERNAL_PASSWORD = envOr("SPRING_DATASOURCE_PASSWORD", "test");
    private static final PostgreSQLContainer<?> POSTGRES = startContainer();

    @Autowired
    private BusinessDeliverableRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID taskId;
    private UUID runId;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> EXTERNAL_URL != null ? EXTERNAL_URL : POSTGRES.getJdbcUrl());
        registry.add("spring.datasource.username", () -> EXTERNAL_URL != null ? EXTERNAL_USER : "test");
        registry.add("spring.datasource.password", () -> EXTERNAL_URL != null ? EXTERNAL_PASSWORD : "test");
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    }

    @BeforeEach
    void seed() {
        assumeTrue(EXTERNAL_URL != null || POSTGRES != null,
                "需要 SPRING_DATASOURCE_URL 或可用的 Docker");
        // 每个用例都 seed 一份新数据；不清表的话计数会随用例数累加，断言就只是数行数。
        jdbc.execute("delete from business_deliverables");
        jdbc.execute("delete from task_runs");
        jdbc.execute("delete from task_definitions");
        jdbc.execute("""
                create table if not exists task_definitions (
                    id uuid primary key,
                    tenant_id varchar(64) not null,
                    name varchar(128) not null,
                    goal text not null,
                    task_type varchar(32) not null,
                    trigger_type varchar(32) not null default 'MANUAL',
                    status varchar(32) not null default 'DRAFT',
                    agent_id varchar(64) not null,
                    deliverable_specs text not null,
                    created_at timestamptz not null default now(),
                    updated_at timestamptz not null default now())
                """);
        jdbc.execute("""
                create table if not exists task_runs (
                    id uuid primary key,
                    tenant_id varchar(64) not null,
                    task_definition_id uuid not null references task_definitions(id),
                    status varchar(32) not null,
                    idempotency_key varchar(256) not null,
                    trigger_source varchar(64) not null,
                    created_at timestamptz not null default now(),
                    unique (tenant_id, idempotency_key))
                """);
        jdbc.execute("""
                create table if not exists business_deliverables (
                    id uuid primary key,
                    tenant_id varchar(64) not null,
                    task_run_id uuid not null references task_runs(id) on delete cascade,
                    type varchar(32) not null,
                    name varchar(128) not null,
                    status varchar(32) not null,
                    resource_uri text,
                    created_at timestamptz not null default now(),
                    updated_at timestamptz not null default now())
                """);

        taskId = UUID.randomUUID();
        runId = UUID.randomUUID();
        jdbc.update("insert into task_definitions (id, tenant_id, name, goal, task_type, trigger_type, status,"
                + " agent_id, deliverable_specs) values (?,?,?,?,?,?,?,?,?)",
                taskId, TENANT, "季度销售报告", "产出季度销售报告", "ANALYSIS", "MANUAL", "DRAFT",
                "agent-sales", "[]");
        jdbc.update("insert into task_runs (id, tenant_id, task_definition_id, status, idempotency_key,"
                + " trigger_source) values (?,?,?,?,?,?)",
                runId, TENANT, taskId, "SUCCESS", "idem-" + runId, "MANUAL");
        jdbc.update("insert into business_deliverables (id, tenant_id, task_run_id, type, name, status)"
                + " values (?,?,?,?,?,?)",
                UUID.randomUUID(), TENANT, runId, "REPORT", "2026 Q3 Sales Report", "READY");
        jdbc.update("insert into business_deliverables (id, tenant_id, task_run_id, type, name, status)"
                + " values (?,?,?,?,?,?)",
                UUID.randomUUID(), TENANT, runId, "CHART", "客户留存分布图", "READY");
    }

    @Test
    void search_without_keyword_returns_all_deliverables() {
        Page<BusinessDeliverableListItemDto> page = repository.search(
                TENANT, null, null, null, null, PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(BusinessDeliverableListItemDto::taskId)
                .containsOnly(taskId);
    }

    @Test
    void search_with_keyword_filters_case_insensitively() {
        Page<BusinessDeliverableListItemDto> page = repository.search(
                TENANT, null, null, null, "sales", PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).extracting(BusinessDeliverableListItemDto::name)
                .containsExactly("2026 Q3 Sales Report");
    }

    @Test
    void search_with_keyword_also_matches_task_name() {
        Page<BusinessDeliverableListItemDto> page = repository.search(
                TENANT, null, null, null, "季度销售", PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    @Test
    void search_with_type_and_status_filters() {
        Page<BusinessDeliverableListItemDto> page = repository.search(
                TENANT, null, "CHART", "READY", null, PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).extracting(BusinessDeliverableListItemDto::type)
                .containsExactly("CHART");
    }

    @Test
    void search_with_task_id_filters_by_task() {
        Page<BusinessDeliverableListItemDto> page = repository.search(
                TENANT, taskId, null, null, null, PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    /**
     * 把 keyword 参数的类型钉在 JPQL 里。
     *
     * <p>行为断言只在 PG 18 上抓得住这个 bug（PG 16 上 Hibernate 本来就能推出 VARCHAR），
     * 这条断言在哪个库上都有效：只要有人把 {@code cast(:keyword as string)} 去掉，
     * 参数就会退回未定型，PG 18 上必然回到 lower(bytea)。
     */
    @Test
    void keyword_parameter_type_is_pinned_in_jpql() throws Exception {
        Query query = BusinessDeliverableRepository.class
                .getMethod("search", String.class, UUID.class, String.class, String.class, String.class,
                        org.springframework.data.domain.Pageable.class)
                .getAnnotation(Query.class);

        assertThat(query).isNotNull();
        assertThat(query.value())
                .contains("cast(:keyword as string)")
                .doesNotContain("concat('%', :keyword");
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
        PostgreSQLContainer<?> container = new PostgreSQLContainer<>("postgres:18-alpine")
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
