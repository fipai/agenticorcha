package com.fip.agenticorcha.console.common.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit test for {@link AuthModeResolver}.
 *
 * <p>2026-11-11: the resolver used to fall back to {@code MOCK} when the
 * property was missing. {@code MOCK} synthesizes the principal — roles
 * {@code admin} + {@code platform_admin} — straight from a request header,
 * so a missing property meant "anyone who can reach the port can claim to
 * be an admin". Missing configuration must now be a startup failure.
 */
class AuthModeResolverTest {

    @Test
    @DisplayName("blank mode fails fast instead of falling back to MOCK")
    void blankModeFailsFast() {
        assertThatThrownBy(() -> new AuthModeResolver("  "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must be set explicitly");
    }

    @Test
    @DisplayName("null mode fails fast")
    void nullModeFailsFast() {
        assertThatThrownBy(() -> new AuthModeResolver(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must be set explicitly");
    }

    @Test
    @DisplayName("the failure message names the concrete risk")
    void failureMessageExplainsWhy() {
        assertThatThrownBy(() -> new AuthModeResolver(""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("X-Mock-User")
                .hasMessageContaining("admin");
    }

    @Test
    @DisplayName("an unknown mode fails fast and quotes the bad value")
    void unknownModeFailsFast() {
        assertThatThrownBy(() -> new AuthModeResolver("CAS"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unknown agenticorcha.auth.mode value 'CAS'");
    }

    @Test
    @DisplayName("JWT resolves and reports itself as JWT")
    void jwtResolves() {
        AuthModeResolver resolver = new AuthModeResolver("JWT");
        assertThat(resolver.currentMode()).isEqualTo(AuthMode.JWT);
        assertThat(resolver.isJwt()).isTrue();
        assertThat(resolver.isMock()).isFalse();
    }

    @Test
    @DisplayName("MOCK resolves and reports itself as MOCK")
    void mockResolves() {
        AuthModeResolver resolver = new AuthModeResolver("MOCK");
        assertThat(resolver.currentMode()).isEqualTo(AuthMode.MOCK);
        assertThat(resolver.isMock()).isTrue();
        assertThat(resolver.isJwt()).isFalse();
    }

    @Test
    @DisplayName("parsing is case-insensitive and trims surrounding whitespace")
    void parsingIsLenientAboutCaseAndWhitespace() {
        assertThat(new AuthModeResolver("  jwt  ").currentMode()).isEqualTo(AuthMode.JWT);
        assertThat(new AuthModeResolver("Mock").currentMode()).isEqualTo(AuthMode.MOCK);
    }

    @Test
    @DisplayName("the enum carries no CAS value anymore")
    void casIsGone() {
        assertThat(java.util.Arrays.stream(AuthMode.values()).map(Enum::name))
                .containsExactlyInAnyOrder("JWT", "MOCK");
    }
}
