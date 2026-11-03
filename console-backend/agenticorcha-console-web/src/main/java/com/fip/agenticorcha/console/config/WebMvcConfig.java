package com.fip.agenticorcha.console.config;

import com.fip.agenticorcha.console.api.v1.platform.audit.web.AuditWriteInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置：
 * <ul>
 *   <li>拦截器注册 — 审计写入拦截器把 {@code /api/v1/**} 的写操作落进
 *       {@code audit_logs}；TraceIdFilter 由 backend-errors-page 通过
 *       {@code @Component + OncePerRequestFilter} 自动注册到 Filter chain。</li>
 *   <li>Jackson UTC + ISO 8601 已在 application.yml 中通过 spring.jackson.* 声明，
 *       这里避免重复配置。</li>
 * </ul>
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuditWriteInterceptor auditWriteInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(auditWriteInterceptor).addPathPatterns("/api/v1/**");
    }
}
