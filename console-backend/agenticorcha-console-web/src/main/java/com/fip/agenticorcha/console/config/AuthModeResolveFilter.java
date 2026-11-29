package com.fip.agenticorcha.console.config;

import com.fip.agenticorcha.console.common.auth.AuthMode;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import com.fip.agenticorcha.console.common.auth.LoopbackCaller;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * For {@link AuthMode#MOCK} profiles (dev only). Synthesizes a
 * {@link UserPrincipal} from {@code X-Mock-User} (or a configured default)
 * and binds it to the {@link SecurityContextHolder} so downstream
 * {@code @PreAuthorize} checks behave as if a real JWT was presented.
 *
 * <p>Two gates must both open before a principal is synthesized:
 * <ol>
 *   <li>{@code agenticorcha.auth.mock.enabled=true} <b>and</b> the resolved
 *       mode is {@code MOCK} — an explicit opt-in, never a default;</li>
 *   <li>the caller is this machine ({@link LoopbackCaller}) — the synthesized
 *       principal carries {@code admin} + {@code platform_admin}, so "who may
 *       claim an identity" <em>is</em> the security boundary.</li>
 * </ol>
 *
 * <p>Otherwise the request proceeds unauthenticated and is rejected downstream
 * (401). Failing closed is the point: an unauthenticated request must never
 * be upgraded into an admin one.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuthModeResolveFilter extends OncePerRequestFilter {

    static final String MOCK_USER_HEADER = "X-Mock-User";
    static final String AUTH_MODE_HEADER = "X-Auth-Mode";

    @Value("${agenticorcha.auth.mock.enabled:false}")
    private boolean mockEnabled;

    @Value("${agenticorcha.auth.mock.default-user:dev_admin}")
    private String defaultUser;

    private final AuthModeResolver authModeResolver;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        if (!mockEnabled || authModeResolver.currentMode() != AuthMode.MOCK) {
            chain.doFilter(request, response);
            return;
        }
        if (!LoopbackCaller.isLoopback(request)) {
            log.warn("Mock auth requested from non-loopback remote {}; ignoring",
                    request.getRemoteAddr());
            chain.doFilter(request, response);
            return;
        }

        // Honor a pre-populated security context (e.g. test injected via
        // SecurityMockMvcRequestPostProcessors.authentication) so tests can
        // exercise the full role matrix — owner-only endpoints need a
        // mock principal with the 'owner' role, not just 'admin'.
        if (SecurityContextHolder.getContext().getAuthentication() != null) {
            chain.doFilter(request, response);
            return;
        }

        String user = request.getHeader(MOCK_USER_HEADER);
        UserPrincipal principal = UserPrincipal.mock(
                (user == null || user.isBlank()) ? defaultUser : user);

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, "MOCK", principal.authorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        chain.doFilter(request, response);
    }
}
