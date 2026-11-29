package com.fip.agenticorcha.console.common.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit test for {@link AuthModeGuard} — the profile-independent startup guard.
 *
 * <p>It closes the gap that {@link com.fip.agenticorcha.console.config.ProdAuthGuard}
 * leaves open: a profile other than {@code prod} that runs with
 * {@code mode=MOCK} but {@code mock.enabled=false} would end up in a state
 * where {@code JwtAuthFilter} skips JWT validation <em>and</em> no principal
 * is synthesized. That is fail-closed (everything 401s), not a hole — but it
 * is a broken deployment, and a broken deployment should be visible at
 * startup rather than as a wall of 401s.
 */
class AuthModeGuardTest {

    private static AuthModeGuard guard(String mode, boolean mockEnabled) {
        return new AuthModeGuard(new AuthModeResolver(mode), mockEnabled);
    }

    @Test
    @DisplayName("MOCK with mock.enabled=true starts")
    void mockWithOptInStarts() {
        guard("MOCK", true).afterPropertiesSet();
    }

    @Test
    @DisplayName("MOCK without mock.enabled=true refuses to start")
    void mockWithoutOptInRefusesToStart() {
        assertThatThrownBy(() -> guard("MOCK", false).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mock.enabled");
    }

    @Test
    @DisplayName("JWT starts regardless of the mock flag")
    void jwtStartsRegardless() {
        guard("JWT", false).afterPropertiesSet();
        guard("JWT", true).afterPropertiesSet();
    }

    @Test
    @DisplayName("the failure message explains the forgeable identity")
    void failureMessageExplainsTheRisk() {
        assertThatThrownBy(() -> guard("MOCK", false).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("X-Mock-User");
    }

    @Test
    @DisplayName("the guard runs before the port opens")
    void guardRunsBeforeThePortOpens() {
        assertThat(AuthModeGuard.class)
                .isAssignableTo(org.springframework.beans.factory.InitializingBean.class);
        assertThat(org.springframework.boot.ApplicationRunner.class.isAssignableFrom(AuthModeGuard.class))
                .isFalse();
    }
}
