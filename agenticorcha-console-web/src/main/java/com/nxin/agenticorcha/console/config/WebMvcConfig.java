package com.nxin.agenticorcha.console.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置：
 * <ul>
 *   <li>拦截器注册（TraceIdFilter 等）— 实际拦截器由 backend-errors-page 提供，
 *       这里只保留 Jackson 时区与日期格式的统一设置。</li>
 *   <li>Jackson UTC + ISO 8601 已在 application.yml 中通过 spring.jackson.* 声明，
 *       这里避免重复配置。</li>
 * </ul>
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    // 拦截器注册槽位：TraceIdFilter 由 backend-errors-page 通过
    // @Component + OncePerRequestFilter 自动注册到 Filter chain，无需 WebMvcInterceptor。
    // 保留本类作为后续 Interceptor（例如 @PreAuthorize 之外的请求级 trace 透传）
    // 的注册入口。
}
