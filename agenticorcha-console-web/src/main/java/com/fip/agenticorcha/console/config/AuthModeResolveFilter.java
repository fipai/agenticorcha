package com.nxin.agenticorcha.console.config;

import com.nxin.agenticorcha.console.common.auth.AuthMode;
import com.nxin.agenticorcha.console.common.auth.AuthModeResolver;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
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
 * <p>Restricted to loopback callers ({@code 127.0.0.1} / {@code localhost} /
 * {@code 0:0:0:0:0:0:0:1}) so it cannot be tricked from the open internet.
 * Skipped entirely when {@code agenticorcha.auth.mock.enabled=false} (prod).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuthModeResolveFilter extends OncePerRequestFilter {

    static final String MOCK_USER_HEADER = "X-Mock-User";
    static final String AUTH_MODE_HEADER = "X-Auth-Mode";

    private static final Set<String> LOOPBACK_REMOTES = Set.of(
            "127.0.0.1", "0:0:0:0:0:0:0:1", "::1", "localhost");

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
        if (!isLoopback(request)) {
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

    private static boolean isLoopback(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            // Trust forwarded chain only when first hop is loopback (dev reverse proxy).
            String first = forwarded.split(",", 2)[0].trim();
            return LOOPBACK_REMOTES.contains(first);
        }
        return remote != null && LOOPBACK_REMOTES.contains(remote);
    }
}