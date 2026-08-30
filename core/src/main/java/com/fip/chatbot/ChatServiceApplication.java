package com.nxin.chatbot;

import com.ctrip.framework.apollo.spring.annotation.EnableApolloConfig;
import com.nxin.common.constants.RuntimeIdentity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.elasticsearch.ElasticsearchClientAutoConfiguration;
import org.springframework.boot.autoconfigure.http.client.HttpClientAutoConfiguration;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.boot.web.servlet.ServletComponentScan;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Agenticorcha Console Service 主应用类
 * 
 * @author agenticorcha-console-service
 * @since 2025-01-08
 */
@EnableAsync(proxyTargetClass = true)
@EnableApolloConfig({"public", "application"})
@ServletComponentScan
@SpringBootApplication(
    exclude = {
        ElasticsearchClientAutoConfiguration.class,
        HttpClientAutoConfiguration.class,
        RestClientAutoConfiguration.class
    },
    scanBasePackages = {"com.nxin.chatbot"}  // 明确指定扫描包，避免扫描不必要的包
)
@Slf4j
public class ChatServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(ChatServiceApplication.class, args);
        log.info("欢迎使用AI服务！serviceMode={}, legacy={}, modern={}, outbound={}, time:{}",
                RuntimeIdentity.mode(), RuntimeIdentity.legacyName(), RuntimeIdentity.modernName(),
                RuntimeIdentity.outboundName(), System.currentTimeMillis());
    }

}
