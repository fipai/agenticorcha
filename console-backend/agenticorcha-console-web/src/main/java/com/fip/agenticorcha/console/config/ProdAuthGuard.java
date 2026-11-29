package com.fip.agenticorcha.console.config;

import com.fip.agenticorcha.console.common.auth.AuthMode;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import com.fip.agenticorcha.console.integration.fip.FipInternalTokenProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Hardens the production profile: refuses to start if
 * <ul>
 *   <li>{@code agenticorcha.auth.mode} is not {@code JWT}, or</li>
 *   <li>{@code agenticorcha.auth.mock.enabled} is {@code true}, or</li>
 *   <li>{@code agenticorcha.fip.api-token} is blank / a published dev default /
 *       shorter than {@value #MIN_INTERNAL_TOKEN_LENGTH} chars.</li>
 * </ul>
 *
 * <p>Either misconfiguration would silently allow unauthenticated requests in
 * production. Fail-fast at startup is preferred over a runtime security gap.
 *
 * <p>The token check exists because the dev default {@code dev-internal-123}
 * is committed to this repository: it was still serving as the production
 * credential for fip's write endpoints until it was rotated on 2026-11-04.
 * A value that has been public is no longer a secret, so production refuses
 * to boot with it.
 *
 * <p><b>Timing.</b> This used to be an {@code ApplicationRunner}, which runs
 * <em>after</em> {@code finishRefresh()} — Tomcat had already opened the port,
 * so a misconfigured production instance was briefly reachable with the wrong
 * auth mode before it died. It is an {@link InitializingBean} now: the check
 * fires during {@code finishBeanFactoryInitialization()}, before the port is
 * ever opened.
 */
@Component
@Profile("prod")
@Slf4j
public class ProdAuthGuard implements InitializingBean {

    /** Dev defaults that have been committed to this repository. */
    private static final Set<String> PUBLISHED_WEAK_TOKENS = Set.of(
            "dev-internal-123",
            "change-me-internal",
            "your-random-token",
            "your-random-internal-token");

    private static final int MIN_INTERNAL_TOKEN_LENGTH = 32;

    private final AuthModeResolver authModeResolver;
    private final FipInternalTokenProvider fipInternalTokenProvider;
    private final boolean mockEnabled;

    public ProdAuthGuard(AuthModeResolver authModeResolver,
                         FipInternalTokenProvider fipInternalTokenProvider,
                         @Value("${agenticorcha.auth.mock.enabled:false}") boolean mockEnabled) {
        this.authModeResolver = authModeResolver;
        this.fipInternalTokenProvider = fipInternalTokenProvider;
        this.mockEnabled = mockEnabled;
    }

    @Override
    public void afterPropertiesSet() {
        AuthMode mode = authModeResolver.currentMode();
        if (!authModeResolver.isJwt()) {
            throw new IllegalStateException(
                    "Refusing to start in 'prod' profile with agenticorcha.auth.mode=" + mode
                            + ". Production MUST use JWT authentication.");
        }
        if (mockEnabled) {
            throw new IllegalStateException(
                    "Refusing to start in 'prod' profile with agenticorcha.auth.mock.enabled=true. "
                            + "Disable mock auth for production deployments.");
        }
        assertStrongInternalToken();
        log.info("ProdAuthGuard OK: auth.mode={}, mock.enabled={}", mode, mockEnabled);
    }

    private void assertStrongInternalToken() {
        String token = fipInternalTokenProvider.currentToken();
        if (token == null || token.isBlank()) {
            throw new IllegalStateException(
                    "Refusing to start in 'prod' profile with blank agenticorcha.fip.api-token. "
                            + "Generate one with: openssl rand -hex 32");
        }
        if (PUBLISHED_WEAK_TOKENS.contains(token)) {
            throw new IllegalStateException(
                    "Refusing to start in 'prod' profile: agenticorcha.fip.api-token is a dev default "
                            + "that is published in this repository. Generate one with: openssl rand -hex 32");
        }
        if (token.length() < MIN_INTERNAL_TOKEN_LENGTH) {
            throw new IllegalStateException(
                    "Refusing to start in 'prod' profile: agenticorcha.fip.api-token is shorter than "
                            + MIN_INTERNAL_TOKEN_LENGTH + " chars. Generate one with: openssl rand -hex 32");
        }
    }
}
