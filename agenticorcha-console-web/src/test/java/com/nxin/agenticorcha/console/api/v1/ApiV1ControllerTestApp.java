package com.nxin.agenticorcha.console.api.v1;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

/**
 * Test bootstrap for {@code /api/v1/} controller tests.
 *
 * <p>Scans the full console package so {@code @RestController} /
 * {@code @Service} / {@code @Component} classes under {@code api.v1.builder},
 * {@code api.v1.dashboard}, {@code integration.fip}, and {@code common} are
 * available — but limits explicit controller discovery to the
 * builder-agents + dashboard surfaces to keep tests focused.
 *
 * <p>Production-only configuration classes (security filters, JWKS-backed
 * JwtDecoder) are loaded but their dependencies are overridden in each test
 * class via {@code spring.autoconfigure.exclude} + {@code @DynamicPropertySource}.
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan(basePackages = {
        "com.nxin.agenticorcha.console.api.v1.builder",
        "com.nxin.agenticorcha.console.api.v1.dashboard",
        "com.nxin.agenticorcha.console.api.v1.platform",
        "com.nxin.agenticorcha.console.api.v1.runtime",
        "com.nxin.agenticorcha.console.common",
        "com.nxin.agenticorcha.console.config",
        "com.nxin.agenticorcha.console.integration.fip",
        "com.nxin.agenticorcha.console.web"
})
public class ApiV1ControllerTestApp {
}