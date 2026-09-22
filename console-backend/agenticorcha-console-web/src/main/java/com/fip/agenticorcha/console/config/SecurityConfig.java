package com.fip.agenticorcha.console.config;

import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.error.ErrorResponse;
import com.fip.agenticorcha.console.web.TraceIdFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Filter chain for AgenticOrchaConsole. Order:
 *
 * <pre>
 *   request → TraceIdFilter
 *           → AuthModeResolveFilter
 *           → JwtAuthFilter
 *           → UsernamePasswordAuthenticationFilter
 *           → AuthorizationFilter (per-endpoint @PreAuthorize)
 * </pre>
 *
 * <p>Permits unauthenticated access to liveness/docs endpoints only.
 * Everything else requires either a valid JWT (production) or a Mock principal
 * populated by {@link AuthModeResolveFilter} (dev).
 *
 * <p>Authentication entry-point and access-denied handler render our standard
 * {@link ErrorResponse} envelope so callers see the same JSON shape regardless
 * of whether the failure is "no token" or "token valid but policy says no".
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String[] PUBLIC_PATHS = {
            "/health",
            "/ready",
            "/v3/api-docs",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/actuator/health",
            "/actuator/health/**",
            "/actuator/info",
            "/actuator/prometheus",
            // LegacyCompatController — dev-only stubs for the ruoyi-style
            // permission boot path. See LegacyCompatController javadoc.
            "/login",
            "/getRouters",
            "/api/admin/v1/permission/list/check"
    };

    private final TraceIdFilter traceIdFilter;
    private final AuthModeResolveFilter authModeResolveFilter;
    private final JwtAuthFilter jwtAuthFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authz -> authz
                        .requestMatchers(PUBLIC_PATHS).permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(traceIdFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(authModeResolveFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint(authenticationEntryPoint())
                        .accessDeniedHandler(accessDeniedHandler()));
        return http.build();
    }

    @Bean
    public org.springframework.security.web.AuthenticationEntryPoint authenticationEntryPoint() {
        return (request, response, authException) ->
                ErrorResponse.of(request, ErrorCode.AUTH_INVALID_TOKEN, authException.getMessage())
                        .writeTo(response);
    }

    @Bean
    public AccessDeniedHandler accessDeniedHandler() {
        return (request, response, accessDenied) ->
                ErrorResponse.of(request, ErrorCode.AUTH_FORBIDDEN, accessDenied.getMessage())
                        .writeTo(response);
    }

    /** Exposed so other beans (e.g. tests) can inject it. */
    @Bean
    @org.springframework.context.annotation.Lazy
    HttpStatusEntryPoint defaultEntryPoint() {
        return new HttpStatusEntryPoint(org.springframework.http.HttpStatus.UNAUTHORIZED);
    }
}