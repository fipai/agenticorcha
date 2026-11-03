package com.fip.agenticorcha.console.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import com.fip.agenticorcha.console.integration.fip.FipInternalTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Pure unit test for {@link ProdAuthGuard} — no Spring context needed.
 *
 * <p>The guard reads three things: {@code agenticorcha.auth.mode},
 * {@code agenticorcha.auth.mock.enabled} and the internal token that
 * Console hands to fip's write endpoints. For prod, mode must NOT be
 * {@code MOCK}, mock must be disabled, and the token must not be a value
 * that is published in this repository.
 */
class ProdAuthGuardTest {

    private static final String STRONG_TOKEN = "0123456789abcdef0123456789abcdef";

    private static ProdAuthGuard guardWith(String mode, boolean mockEnabled, String token) {
        ProdAuthGuard guard = new ProdAuthGuard(
                new AuthModeResolver(mode), new FipInternalTokenProvider(token));
        ReflectionTestUtils.setField(guard, "mockEnabled", mockEnabled);
        return guard;
    }

    @Test
    @DisplayName("passes when mode=JWT, mock disabled and token is strong")
    void passesInProdMode() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("agenticorcha.auth.mode", "JWT")
                .withProperty("agenticorcha.auth.mock.enabled", "false");

        guardWith("JWT", false, STRONG_TOKEN).run(null);
        assertThat(env.getProperty("agenticorcha.auth.mode")).isEqualTo("JWT");
    }

    @Test
    @DisplayName("passes when mode=CAS and mock.enabled=false")
    void passesWhenCas() {
        guardWith("CAS", false, STRONG_TOKEN).run(null);
    }

    @Test
    @DisplayName("fails to start when mode=MOCK")
    void failsWhenModeIsMock() {
        ProdAuthGuard guard = guardWith("MOCK", false, STRONG_TOKEN);
        assertThatThrownBy(() -> guard.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mode=MOCK");
    }

    @Test
    @DisplayName("fails to start when mock.enabled=true regardless of mode")
    void failsWhenMockEnabled() {
        ProdAuthGuard guard = guardWith("JWT", true, STRONG_TOKEN);
        assertThatThrownBy(() -> guard.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mock.enabled=true");
    }

    @Test
    @DisplayName("fails to start when the internal token is the published dev default")
    void failsWhenTokenIsPublishedDevDefault() {
        ProdAuthGuard guard = guardWith("JWT", false, "dev-internal-123");
        assertThatThrownBy(() -> guard.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("published in this repository");
    }

    @Test
    @DisplayName("fails to start when the internal token is blank")
    void failsWhenTokenIsBlank() {
        ProdAuthGuard guard = guardWith("JWT", false, "  ");
        assertThatThrownBy(() -> guard.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("blank");
    }

    @Test
    @DisplayName("fails to start when the internal token is too short")
    void failsWhenTokenIsTooShort() {
        ProdAuthGuard guard = guardWith("JWT", false, "short-token-value");
        assertThatThrownBy(() -> guard.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("shorter than");
    }
}
