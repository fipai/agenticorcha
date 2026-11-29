package com.fip.agenticorcha.console.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fip.agenticorcha.console.common.auth.AuthMode;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit test for {@link AuthModeResolveFilter} — the dev-only identity
 * synthesizer.
 *
 * <p>The synthesized principal carries {@code admin} + {@code platform_admin},
 * so "who may claim an identity" <em>is</em> the security boundary. Two gates
 * must both open: the resolved mode is {@code MOCK} <b>and</b>
 * {@code mock.enabled=true}, and the caller is this machine.
 *
 * <p>The load-bearing case is {@link #forgedForwardedForFromRemoteIsRejected()}:
 * before 2026-11-11 the locality check read only the first
 * {@code X-Forwarded-For} entry and ignored the peer address whenever that
 * header was present — so any remote client could claim locality by sending
 * {@code X-Forwarded-For: 127.0.0.1}.
 */
class AuthModeResolveFilterTest {

    private static final class RecordingChain implements FilterChain {
        private boolean invoked;

        @Override
        public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
            invoked = true;
        }
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private static AuthModeResolveFilter filter(String mode, boolean mockEnabled) {
        AuthModeResolveFilter filter = new AuthModeResolveFilter(new AuthModeResolver(mode));
        ReflectionTestUtils.setField(filter, "mockEnabled", mockEnabled);
        ReflectionTestUtils.setField(filter, "defaultUser", "dev_admin");
        return filter;
    }

    private static MockHttpServletRequest request(String remoteAddr) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/me");
        req.setRemoteAddr(remoteAddr);
        return req;
    }

    private static Authentication currentAuthentication() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    @Test
    @DisplayName("MOCK + opt-in + loopback caller synthesizes a principal")
    void mockOnLoopbackSynthesizesPrincipal() throws Exception {
        RecordingChain chain = new RecordingChain();
        filter("MOCK", true).doFilter(request("127.0.0.1"), new MockHttpServletResponse(), chain);

        assertThat(chain.invoked).isTrue();
        assertThat(currentAuthentication()).isNotNull();
        assertThat(currentAuthentication().getPrincipal()).isInstanceOf(UserPrincipal.class);
        UserPrincipal principal = (UserPrincipal) currentAuthentication().getPrincipal();
        assertThat(principal.source()).isEqualTo(UserPrincipal.SOURCE_MOCK);
        assertThat(principal.roles()).contains("admin");
        assertThat(principal.platformRoles()).contains("platform_admin");
    }

    @Test
    @DisplayName("the X-Mock-User header chooses the synthesized identity")
    void mockUserHeaderIsHonoured() throws Exception {
        RecordingChain chain = new RecordingChain();
        MockHttpServletRequest req = request("127.0.0.1");
        req.addHeader("X-Mock-User", "someone-else");
        filter("MOCK", true).doFilter(req, new MockHttpServletResponse(), chain);

        UserPrincipal principal = (UserPrincipal) currentAuthentication().getPrincipal();
        assertThat(principal.username()).isEqualTo("someone-else");
    }

    @Test
    @DisplayName("mock.enabled=false means no principal is synthesized")
    void mockDisabledSynthesizesNothing() throws Exception {
        RecordingChain chain = new RecordingChain();
        filter("MOCK", false).doFilter(request("127.0.0.1"), new MockHttpServletResponse(), chain);

        assertThat(chain.invoked).isTrue();
        assertThat(currentAuthentication()).isNull();
    }

    @Test
    @DisplayName("JWT mode never synthesizes a principal")
    void jwtModeSynthesizesNothing() throws Exception {
        RecordingChain chain = new RecordingChain();
        filter("JWT", true).doFilter(request("127.0.0.1"), new MockHttpServletResponse(), chain);

        assertThat(chain.invoked).isTrue();
        assertThat(currentAuthentication()).isNull();
    }

    @Test
    @DisplayName("a remote caller cannot claim an identity")
    void remoteCallerSynthesizesNothing() throws Exception {
        RecordingChain chain = new RecordingChain();
        filter("MOCK", true).doFilter(request("10.0.0.5"), new MockHttpServletResponse(), chain);

        assertThat(chain.invoked).isTrue();
        assertThat(currentAuthentication()).isNull();
    }

    @Test
    @DisplayName("a remote caller forging X-Forwarded-For: 127.0.0.1 is rejected")
    void forgedForwardedForFromRemoteIsRejected() throws Exception {
        RecordingChain chain = new RecordingChain();
        MockHttpServletRequest req = request("10.0.0.5");
        req.addHeader("X-Forwarded-For", "127.0.0.1");
        req.addHeader("X-Mock-User", "admin");
        filter("MOCK", true).doFilter(req, new MockHttpServletResponse(), chain);

        assertThat(chain.invoked).isTrue();
        assertThat(currentAuthentication()).isNull();
    }

    @Test
    @DisplayName("a loopback caller with a non-loopback hop in the chain is rejected")
    void mixedForwardedChainIsRejected() throws Exception {
        RecordingChain chain = new RecordingChain();
        MockHttpServletRequest req = request("127.0.0.1");
        req.addHeader("X-Forwarded-For", "127.0.0.1, 203.0.113.9");
        filter("MOCK", true).doFilter(req, new MockHttpServletResponse(), chain);

        assertThat(currentAuthentication()).isNull();
    }

    @Test
    @DisplayName("an already-authenticated context is left alone")
    void prePopulatedContextIsPreserved() throws Exception {
        Authentication existing = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                "already-there", "n/a", java.util.List.of());
        SecurityContextHolder.getContext().setAuthentication(existing);

        RecordingChain chain = new RecordingChain();
        filter("MOCK", true).doFilter(request("127.0.0.1"), new MockHttpServletResponse(), chain);

        assertThat(currentAuthentication()).isSameAs(existing);
    }

    @Test
    @DisplayName("the filter only knows about JWT and MOCK")
    void onlyTwoModesExist() {
        assertThat(AuthMode.values()).containsExactly(AuthMode.JWT, AuthMode.MOCK);
    }
}
