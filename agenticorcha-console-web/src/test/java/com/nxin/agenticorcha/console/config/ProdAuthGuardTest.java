package com.nxin.agenticorcha.console.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nxin.agenticorcha.console.common.auth.AuthModeResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Pure unit test for {@link ProdAuthGuard} — no Spring context needed.
 *
 * <p>The guard reads two properties: {@code agenticorcha.auth.mode} and
 * {@code agenticorcha.auth.mock.enabled}. For prod, mode must NOT be
 * {@code MOCK} and mock must be disabled.
 */
class ProdAuthGuardTest {

    @Test
    @DisplayName("passes when mode=JWT and mock.enabled=false")
    void passesInProdMode() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("agenticorcha.auth.mode", "JWT")
                .withProperty("agenticorcha.auth.mock.enabled", "false");

        ProdAuthGuard guard = new ProdAuthGuard(new AuthModeResolver("JWT"));
        ReflectionTestUtils.setField(guard, "mockEnabled", false);
        guard.run(null);
        assertThat(env.getProperty("agenticorcha.auth.mode")).isEqualTo("JWT");
    }

    @Test
    @DisplayName("passes when mode=CAS and mock.enabled=false")
    void passesWhenCas() {
        ProdAuthGuard guard = new ProdAuthGuard(new AuthModeResolver("CAS"));
        ReflectionTestUtils.setField(guard, "mockEnabled", false);
        guard.run(null);
    }

    @Test
    @DisplayName("fails to start when mode=MOCK")
    void failsWhenModeIsMock() {
        ProdAuthGuard guard = new ProdAuthGuard(new AuthModeResolver("MOCK"));
        ReflectionTestUtils.setField(guard, "mockEnabled", false);
        assertThatThrownBy(() -> guard.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mode=MOCK");
    }

    @Test
    @DisplayName("fails to start when mock.enabled=true regardless of mode")
    void failsWhenMockEnabled() {
        ProdAuthGuard guard = new ProdAuthGuard(new AuthModeResolver("JWT"));
        ReflectionTestUtils.setField(guard, "mockEnabled", true);
        assertThatThrownBy(() -> guard.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mock.enabled=true");
    }
}