package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.common.circuitbreaker.configuration.CircuitBreakerConfigCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

@Configuration
public class FipConfig {

    @Bean(name = "fipAgentRestTemplate")
    public RestTemplate fipAgentRestTemplate(
            RestTemplateBuilder builder,
            @Value("${agenticorcha.fip.connect-timeout-ms}") int connectTimeoutMs,
            @Value("${agenticorcha.fip.read-timeout-ms}") int readTimeoutMs,
            @Value("${agenticorcha.fip.agent-base-url}") String baseUrl,
            TraceIdInterceptor traceIdInterceptor,
            InternalTokenInterceptor internalTokenInterceptor) {
        return builder
                .rootUri(baseUrl)
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .readTimeout(Duration.ofMillis(readTimeoutMs))
                .additionalInterceptors(traceIdInterceptor, internalTokenInterceptor)
                .build();
    }

    @Bean(name = "fipUnifiedRestTemplate")
    public RestTemplate fipUnifiedRestTemplate(
            RestTemplateBuilder builder,
            @Value("${agenticorcha.fip.connect-timeout-ms}") int connectTimeoutMs,
            @Value("${agenticorcha.fip.read-timeout-ms}") int readTimeoutMs,
            @Value("${agenticorcha.fip.unified-base-url}") String baseUrl,
            TraceIdInterceptor traceIdInterceptor,
            InternalTokenInterceptor internalTokenInterceptor) {
        return builder
                .rootUri(baseUrl)
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .readTimeout(Duration.ofMillis(readTimeoutMs))
                .additionalInterceptors(traceIdInterceptor, internalTokenInterceptor)
                .build();
    }

    @Bean(name = "fipDirectLlmRestTemplate")
    public RestTemplate fipDirectLlmRestTemplate(
            RestTemplateBuilder builder,
            @Value("${agenticorcha.fip.connect-timeout-ms}") int connectTimeoutMs,
            @Value("${agenticorcha.fip.read-timeout-ms}") int readTimeoutMs,
            @Value("${agenticorcha.fip.directllm-base-url}") String baseUrl,
            TraceIdInterceptor traceIdInterceptor,
            InternalTokenInterceptor internalTokenInterceptor) {
        return builder
                .rootUri(baseUrl)
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .readTimeout(Duration.ofMillis(readTimeoutMs))
                .additionalInterceptors(traceIdInterceptor, internalTokenInterceptor)
                .build();
    }

    @Bean(name = "decisionOpsRestTemplate")
    public RestTemplate decisionOpsRestTemplate(
            RestTemplateBuilder builder,
            @Value("${agenticorcha.fip.connect-timeout-ms}") int connectTimeoutMs,
            @Value("${agenticorcha.fip.read-timeout-ms}") int readTimeoutMs,
            @Value("${agenticorcha.fip.decisionops-base-url}") String baseUrl,
            TraceIdInterceptor traceIdInterceptor) {
        return builder
                .rootUri(baseUrl)
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .readTimeout(Duration.ofMillis(readTimeoutMs))
                .additionalInterceptors(traceIdInterceptor)
                .build();
    }

    @Bean
    public CircuitBreakerConfigCustomizer fipAgentBreakerCustomizer() {
        return CircuitBreakerConfigCustomizer.of("fip-agent", builder ->
                builder.slidingWindowSize(10)
                        .failureRateThreshold(50)
                        .ignoreExceptions(
                                org.springframework.web.client.HttpClientErrorException.class,
                                org.springframework.web.client.HttpStatusCodeException.class));
    }

    @Bean
    public CircuitBreakerConfigCustomizer fipUnifiedBreakerCustomizer() {
        return CircuitBreakerConfigCustomizer.of("fip-unified", builder ->
                builder.slidingWindowSize(10)
                        .failureRateThreshold(50)
                        .ignoreExceptions(
                                org.springframework.web.client.HttpClientErrorException.class,
                                org.springframework.web.client.HttpStatusCodeException.class));
    }

    @Bean
    public CircuitBreakerConfigCustomizer fipDirectLlmBreakerCustomizer() {
        return CircuitBreakerConfigCustomizer.of("fip-directllm", builder ->
                builder.slidingWindowSize(10)
                        .failureRateThreshold(50)
                        .ignoreExceptions(
                                org.springframework.web.client.HttpClientErrorException.class,
                                org.springframework.web.client.HttpStatusCodeException.class));
    }
}
