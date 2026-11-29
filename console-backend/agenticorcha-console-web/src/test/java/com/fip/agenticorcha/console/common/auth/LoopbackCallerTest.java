package com.fip.agenticorcha.console.common.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Unit test for {@link LoopbackCaller}.
 *
 * <p>The point of this class is the second rule: a request is "local" only
 * when the peer address <em>and every</em> forwarded-for entry are loopback.
 * A client that can reach the port must not be able to claim locality just
 * by sending {@code X-Forwarded-For: 127.0.0.1}.
 */
class LoopbackCallerTest {

    private static MockHttpServletRequest request(String remoteAddr) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/me");
        req.setRemoteAddr(remoteAddr);
        return req;
    }

    @Test
    @DisplayName("a plain loopback peer is local")
    void loopbackPeerIsLocal() {
        assertThat(LoopbackCaller.isLoopback(request("127.0.0.1"))).isTrue();
        assertThat(LoopbackCaller.isLoopback(request("::1"))).isTrue();
        assertThat(LoopbackCaller.isLoopback(request("::ffff:127.0.0.1"))).isTrue();
    }

    @Test
    @DisplayName("a non-loopback peer is not local")
    void remotePeerIsNotLocal() {
        assertThat(LoopbackCaller.isLoopback(request("10.0.0.5"))).isFalse();
        assertThat(LoopbackCaller.isLoopback(request("203.0.113.7"))).isFalse();
    }

    @Test
    @DisplayName("a null remote address is not local")
    void nullRemoteIsNotLocal() {
        assertThat(LoopbackCaller.isLoopback(request(null))).isFalse();
    }

    @Test
    @DisplayName("a remote peer that forges X-Forwarded-For: 127.0.0.1 is NOT local")
    void forgedForwardedForIsRejected() {
        MockHttpServletRequest req = request("10.0.0.5");
        req.addHeader("X-Forwarded-For", "127.0.0.1");
        assertThat(LoopbackCaller.isLoopback(req)).isFalse();
    }

    @Test
    @DisplayName("every entry of a multi-hop X-Forwarded-For must be loopback")
    void anyNonLoopbackHopIsRejected() {
        MockHttpServletRequest req = request("127.0.0.1");
        req.addHeader("X-Forwarded-For", "127.0.0.1, 10.0.0.5");
        assertThat(LoopbackCaller.isLoopback(req)).isFalse();
    }

    @Test
    @DisplayName("a fully loopback forwarded chain is still local")
    void allLoopbackHopsAreAccepted() {
        MockHttpServletRequest req = request("127.0.0.1");
        req.addHeader("X-Forwarded-For", "127.0.0.1, ::1");
        assertThat(LoopbackCaller.isLoopback(req)).isTrue();
    }

    @Test
    @DisplayName("only the canonical loopback addresses count, not all of 127.0.0.0/8")
    void otherAddressesInThe127BlockAreNotLoopback() {
        MockHttpServletRequest req = request("127.0.0.2");
        assertThat(LoopbackCaller.isLoopback(req)).isFalse();
    }

    @Test
    @DisplayName("a forged X-Real-IP is rejected too")
    void forgedRealIpIsRejected() {
        MockHttpServletRequest req = request("203.0.113.7");
        req.addHeader("X-Real-IP", "127.0.0.1");
        assertThat(LoopbackCaller.isLoopback(req)).isFalse();
    }

    @Test
    @DisplayName("a blank forwarded entry is ignored, not treated as a rejection")
    void blankForwardedEntryIsIgnored() {
        MockHttpServletRequest req = request("127.0.0.1");
        req.addHeader("X-Forwarded-For", "127.0.0.1, ");
        assertThat(LoopbackCaller.isLoopback(req)).isTrue();
    }

    @Test
    @DisplayName("bracketed IPv6 in a forwarded header is parsed")
    void bracketedIpv6IsParsed() {
        MockHttpServletRequest req = request("127.0.0.1");
        req.addHeader("X-Forwarded-For", "[::1]");
        assertThat(LoopbackCaller.isLoopback(req)).isTrue();
    }
}
