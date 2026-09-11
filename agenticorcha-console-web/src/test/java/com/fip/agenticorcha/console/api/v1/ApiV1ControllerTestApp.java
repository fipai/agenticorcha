package com.fip.agenticorcha.console.api.v1;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

/**
 * Test bootstrap for {@code /api/v1/} controller tests.
 *
 * <p>Scans the full console package tree so any new {@code @RestController} /
 * {@code @Service} / {@code @Component} is picked up automatically. New
 * controllers added under {@code api.v1.*} are immediately available in
 * MockMvc tests; add {@code @Import(Phase4BuilderTestSupport.class)} on
 * any test that needs the JPA-backed controllers (ComponentController,
 * WorkflowController, etc.) to have their repositories mocked.
 *
 * <p>Production-only configuration classes (security filters, JWKS-backed
 * JwtDecoder) are loaded but their dependencies are overridden in each test
 * class via {@code spring.autoconfigure.exclude} + {@code @DynamicPropertySource}.
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan(basePackages = "com.fip.agenticorcha.console")
public class ApiV1ControllerTestApp {
}