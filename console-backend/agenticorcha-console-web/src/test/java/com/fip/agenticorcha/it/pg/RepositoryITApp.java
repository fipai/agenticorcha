package com.fip.agenticorcha.it.pg;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.elasticsearch.ElasticsearchClientAutoConfiguration;
import org.springframework.boot.autoconfigure.http.client.HttpClientAutoConfiguration;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * 跑在真实 PostgreSQL 上的仓储测试用的启动类。
 *
 * <p>只开 JPA 这一层，不做组件扫描。两个原因：
 * <ul>
 *   <li>{@code AgenticorchaConsoleApplication} 就在 {@code com.fip.agenticorcha.console}
 *       包里，扫根包会把它自己也扫进来，它的 {@code @ComponentScan} 再扫一遍，
 *       于是 {@code Phase4BuilderTestSupport}（{@code @TestConfiguration}）被带进来，
 *       {@code @MockBean} 把真的仓储换成了 Mockito mock —— 测的就不是真仓储了；</li>
 *   <li>仓储层测试不需要 controller / service / 安全过滤那一整套。</li>
 * </ul>
 */
@SpringBootConfiguration
@EnableAutoConfiguration(exclude = {
        JpaRepositoriesAutoConfiguration.class,
        ElasticsearchClientAutoConfiguration.class,
        HttpClientAutoConfiguration.class,
        RestClientAutoConfiguration.class,
        RedisAutoConfiguration.class,
        RedisRepositoriesAutoConfiguration.class
})
@EntityScan(basePackages = "com.fip.agenticorcha.console")
@EnableJpaRepositories(basePackages = "com.fip.agenticorcha.console")
public class RepositoryITApp {
}
