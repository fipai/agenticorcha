package com.fip.agenticorcha.it.pg;

import com.fip.agenticorcha.console.api.v1.tasks.repo.BusinessDeliverableRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 只读探针：在给定数据库上跑一次交付物检索，把 Hibernate 的参数绑定类型打出来。
 *
 * <p>存在的意义：生产 {@code /admin/api/v1/business-deliverables} 报
 * {@code function lower(bytea) does not exist}，而同一份字节码在本地 PostgreSQL 16 上
 * 绑定的是 VARCHAR。字节码、依赖版本、Spring 配置、列类型都逐项比对过，两边一致，
 * 唯一还没隔离的变量就是「数据库本身」。
 *
 * <p>这个探针不 seed、不写库：用一个不存在的租户跑 SELECT，返回 0 行也不影响任何数据。
 * 所以可以直接把 URL 指向生产库做对照。
 */
@SpringBootTest(classes = RepositoryITApp.class, properties = {
        "spring.main.allow-bean-definition-overriding=true",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=none",
        "logging.level.org.hibernate.SQL=DEBUG",
        "logging.level.org.hibernate.orm.jdbc.bind=TRACE"
})
@ActiveProfiles("test")
class BusinessDeliverableSearchProbeIT {

    private static final String NO_SUCH_TENANT = "probe-tenant-does-not-exist";

    @Autowired
    private BusinessDeliverableRepository repository;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        String url = System.getenv("SPRING_DATASOURCE_URL");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> envOr("SPRING_DATASOURCE_USERNAME", "test"));
        registry.add("spring.datasource.password", () -> envOr("SPRING_DATASOURCE_PASSWORD", "test"));
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    }

    @Test
    void probe_binding_type() {
        System.out.println("### PROBE db=" + System.getenv("SPRING_DATASOURCE_URL"));
        System.out.println("### PROBE without keyword -> "
                + repository.search(NO_SUCH_TENANT, null, null, null, null, PageRequest.of(0, 10)).getTotalElements());
        System.out.println("### PROBE with keyword -> "
                + repository.search(NO_SUCH_TENANT, null, null, null, "sales", PageRequest.of(0, 10)).getTotalElements());
    }

    private static String envOr(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
