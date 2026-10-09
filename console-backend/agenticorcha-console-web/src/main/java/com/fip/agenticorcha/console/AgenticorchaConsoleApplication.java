package com.fip.agenticorcha.console;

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
 * <p>只扫描本模块包 {@code com.fip.agenticorcha.console}，避免与
 * {@code com.fip.chatbot.ChatServiceApplication} 双扫描冲突。两个 main 类并存，
 * 各自启动独立的 Spring Boot 上下文。
 *
 * <p>本模块使用 FIP JWT/Mock 鉴权，不需要旧版 CAS session 或 Redis 客户端。
 */
@SpringBootApplication(
    exclude = {
        ElasticsearchClientAutoConfiguration.class,
        HttpClientAutoConfiguration.class,
        RestClientAutoConfiguration.class,
        RedisAutoConfiguration.class,
        RedisRepositoriesAutoConfiguration.class
    }
)
@ComponentScan(
    basePackages = "com.fip.agenticorcha.console",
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
