package com.nxin.agenticorcha.console;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.elasticsearch.ElasticsearchClientAutoConfiguration;
import org.springframework.boot.autoconfigure.http.client.HttpClientAutoConfiguration;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * AgenticOrchaConsole 配置后台入口。
 *
 * <p>只扫描本模块包 {@code com.nxin.agenticorcha.console}，避免与
 * {@code com.nxin.chatbot.ChatServiceApplication} 双扫描冲突。两个 main 类并存，
 * 各自启动独立的 Spring Boot 上下文。
 *
 * <p>显式 exclude {@code core} 模块通过传递依赖带来的 CAS 客户端（仅 core 用）与
 * lettuce Redis 自动装配：本模块使用 FIP JWT/Mock 鉴权，不需要 CAS session 也不
 * 需要 Redis 客户端。CAS 类不在本模块 classpath，使用 {@code excludeName} 字符串
 * 形式按 FQCN 排除。
 */
@SpringBootApplication(
    exclude = {
        ElasticsearchClientAutoConfiguration.class,
        HttpClientAutoConfiguration.class,
        RestClientAutoConfiguration.class,
        RedisAutoConfiguration.class,
        RedisRepositoriesAutoConfiguration.class
    },
    excludeName = {
        "org.jasig.cas.client.boot.autoconfigure.CasAutoConfiguration"
    }
)
@ComponentScan(
    basePackages = "com.nxin.agenticorcha.console",
    excludeFilters = {
        @ComponentScan.Filter(
            type = FilterType.REGEX,
            pattern = "com\\.nxin\\.chatbot\\..*"
        )
    }
)
public class AgenticorchaConsoleApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgenticorchaConsoleApplication.class, args);
    }
}
