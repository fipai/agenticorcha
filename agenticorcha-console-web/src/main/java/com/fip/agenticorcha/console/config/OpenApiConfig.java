package com.nxin.agenticorcha.console.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.servers.Server;
import org.springframework.context.annotation.Configuration;

/**
 * springdoc-openapi 配置：声明 JWT bearerAuth 安全方案，供 platform-ci
 * 后续跑 OpenAPI diff gate。
 */
@Configuration
@OpenAPIDefinition(
    info = @Info(
        title = "AgenticOrchaConsole API",
        version = "v1",
        description = "FIP AgenticOrcha 配置后台 Phase 1 骨架接口"
    ),
    servers = {
        @Server(url = "http://localhost:8081", description = "dev/pre 本地")
    }
)
@SecurityScheme(
    name = "bearerAuth",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    in = SecuritySchemeIn.HEADER,
    description = "FIP JWT (RS256, JWKS: /v3/api-docs 之外的运行时由 JwtDecoder 解析)"
)
public class OpenApiConfig {
}
