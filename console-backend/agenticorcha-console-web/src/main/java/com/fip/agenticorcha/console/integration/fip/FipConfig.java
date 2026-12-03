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

    /**
     * direct-llm 专用通道。
     *
     * <p><b>超时单独给</b>：shared 的 3s connect / 5s read 是给 CRUD 用的，
     * 而 direct-llm 是一次真实的模型生成 —— 生产实测单次 5.4 秒、125 帧，
     * 5 秒的 read 会把正常的长回答砍成超时失败。connect 给 3s（够区分「服务没起来」）。
     *
     * <p><b>挂 InternalTokenInterceptor</b>：direct-llm 的 {@code /fast_direct_llm}
     * 现在要求 {@code X-Internal-Token}（与 unified / Console 共用的共享密钥）。
     * 以前这个端点谁都能打 —— 公网直连 7998 就能让平台替他调大模型。
     * 拦截器同时会带上 slug 形态的 {@code X-Tenant-Id}，direct-llm 不认、忽略即可。
     */
    @Bean(name = "fipDirectLlmRestTemplate")
    public RestTemplate fipDirectLlmRestTemplate(
            RestTemplateBuilder builder,
            @Value("${agenticorcha.fip.directllm-connect-timeout-ms:3000}") int connectTimeoutMs,
            @Value("${agenticorcha.fip.directllm-read-timeout-ms:180000}") int readTimeoutMs,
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

    /**
     * Dashboard 聚合专用通道。
     *
     * <p>与 {@code fipUnifiedRestTemplate} 分开的原因：ECS 只有 1.6GB RAM、swap 满，
     * 跨服务调用偶发 6~30 秒。业务 CRUD 走 fip-unified（3s connect / 5s read + 重试）
     * 可以接受，但 Dashboard 的聚合类接口一次要打多张表，叠加重试最坏能拖到 25 秒。
     *
     * <p>所以这里收紧到 1.5s connect / 8s read，并且调用方
     * ({@link FipDashboardClient}) 一律不加 {@code @Retry}——超时就降级成
     * 「未接入」，而不是把用户挂在白屏上等 25 秒。
     *
     * <p>read 给到 8s：gateway 的聚合端点本身是毫秒级的（实测 5ms），偶发的
     * 几秒慢来自这台机器的资源抖动，不是查询慢。3s 会让指标页随机降级成
     * 「未接入」；8s 足够吃掉抖动，又远小于 25s 的最坏等待。
     */
    @Bean(name = "fipDashboardRestTemplate")
    public RestTemplate fipDashboardRestTemplate(
            RestTemplateBuilder builder,
            @Value("${agenticorcha.fip.dashboard-connect-timeout-ms:1500}") int connectTimeoutMs,
            @Value("${agenticorcha.fip.dashboard-read-timeout-ms:8000}") int readTimeoutMs,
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
