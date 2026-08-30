package com.nxin.agenticorcha.console.config;

import com.nxin.agenticorcha.console.common.auth.AuthMode;
import com.nxin.agenticorcha.console.common.auth.AuthModeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Hardens the production profile: refuses to start if
 * <ul>
 *   <li>{@code agenticorcha.auth.mode} is {@code MOCK}, or</li>
 *   <li>{@code agenticorcha.auth.mock.enabled} is {@code true}.</li>
 * </ul>
 *
 * <p>Either misconfiguration would silently allow unauthenticated requests in
 * production. Fail-fast at startup is preferred over a runtime security gap.
 */
@Component
@Profile("prod")
@RequiredArgsConstructor
@Slf4j
public class ProdAuthGuard implements ApplicationRunner {

    private final AuthModeResolver authModeResolver;

    @Value("${agenticorcha.auth.mock.enabled:false}")
    private boolean mockEnabled;

    @Override
    public void run(ApplicationArguments args) {
        AuthMode mode = authModeResolver.currentMode();
        if (mode == AuthMode.MOCK) {
            throw new IllegalStateException(
                    "Refusing to start in 'prod' profile with agenticorcha.auth.mode=MOCK. "
                            + "Production MUST use JWT (or CAS) authentication.");
        }
        if (mockEnabled) {
            throw new IllegalStateException(
                    "Refusing to start in 'prod' profile with agenticorcha.auth.mock.enabled=true. "
                            + "Disable mock auth for production deployments.");
        }
        log.info("ProdAuthGuard OK: auth.mode={}, mock.enabled={}", mode, mockEnabled);
    }
}