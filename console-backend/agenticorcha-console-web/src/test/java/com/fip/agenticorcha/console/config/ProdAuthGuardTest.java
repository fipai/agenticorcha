package com.fip.agenticorcha.console.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import com.fip.agenticorcha.console.integration.fip.FipInternalTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pure unit test for {@link ProdAuthGuard} — no Spring context needed.
 *
 * <p>The guard reads three things: {@code agenticorcha.auth.mode},
 * {@code agenticorcha.auth.mock.enabled} and the internal token that
 * Console hands to fip's write endpoints. For prod, mode must be
 * {@code JWT}, mock must be disabled, and the token must not be a value
 * that is published in this repository.
 *
 * <p>2026-11-11: the guard used to accept {@code CAS} as "good enough for
 * prod" and used to run as an {@code ApplicationRunner} — i.e. the port was
 * already open when it refused to start. Both are gone: {@code CAS} was a
 * name that promised a trust model no code implemented (it behaved exactly
 * like {@code JWT}), and refusing to start must happen <em>before</em> the
 * port opens.
 */
class ProdAuthGuardTest {

    private static final String STRONG_TOKEN = "0123456789abcdef0123456789abcdef";

    private static ProdAuthGuard guardWith(String mode, boolean mockEnabled, String token) {
        return new ProdAuthGuard(
                new AuthModeResolver(mode), new FipInternalTokenProvider(token), mockEnabled);
    }

    @Test
    @DisplayName("passes when mode=JWT, mock disabled and token is strong")
    void passesInProdMode() {
        guardWith("JWT", false, STRONG_TOKEN).afterPropertiesSet();
    }

    @Test
    @DisplayName("fails to start when mode=MOCK")
    void failsWhenModeIsMock() {
        ProdAuthGuard guard = guardWith("MOCK", false, STRONG_TOKEN);
        assertThatThrownBy(guard::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mode=MOCK");
    }

    @Test
    @DisplayName("fails to start when the mode is blank")
    void failsWhenModeIsBlank() {
        assertThatThrownBy(() -> new AuthModeResolver("  "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must be set explicitly");
    }

    @Test
    @DisplayName("fails to start when mode is an unknown value")
    void failsWhenModeIsUnknown() {
        assertThatThrownBy(() -> new AuthModeResolver("CAS"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unknown agenticorcha.auth.mode value");
    }

    @Test
    @DisplayName("fails to start when mock.enabled=true regardless of mode")
    void failsWhenMockEnabled() {
        ProdAuthGuard guard = guardWith("JWT", true, STRONG_TOKEN);
        assertThatThrownBy(guard::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mock.enabled=true");
    }

    @Test
    @DisplayName("fails to start when the internal token is the published dev default")
    void failsWhenTokenIsPublishedDevDefault() {
        ProdAuthGuard guard = guardWith("JWT", false, "dev-internal-123");
        assertThatThrownBy(guard::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("published in this repository");
    }

    @Test
    @DisplayName("fails to start when the internal token is blank")
    void failsWhenTokenIsBlank() {
        ProdAuthGuard guard = guardWith("JWT", false, "  ");
        assertThatThrownBy(guard::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("blank");
    }

    @Test
    @DisplayName("fails to start when the internal token is too short")
    void failsWhenTokenIsTooShort() {
        ProdAuthGuard guard = guardWith("JWT", false, "short-token-value");
        assertThatThrownBy(guard::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("shorter than");
    }

    @Test
    @DisplayName("guard is an InitializingBean, not an ApplicationRunner")
    void guardFailsBeforeThePortOpens() {
        assertThat(ProdAuthGuard.class)
                .isAssignableTo(org.springframework.beans.factory.InitializingBean.class);
        assertThat(org.springframework.boot.ApplicationRunner.class.isAssignableFrom(ProdAuthGuard.class))
                .isFalse();
    }
}
