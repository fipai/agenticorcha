package com.fip.agenticorcha.console.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.common.auth.AuthMode;
import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.servlet.FilterChain;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * Unit tests for {@link JwtAuthFilter}.
 *
 * <p>Each error scenario is mapped to {@code errorCode} + HTTP status from
 * {@code JWT-CLAIMS-SPEC-v1.md §6}. We test the filter in isolation
 * (no Spring context) with a stubbed {@link JwtDecoder} so we can craft any
 * JWT shape — including malformed ones — without spinning up JWKS, WireMock,
 * or Nimbus.
 */
class JwtAuthFilterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();

    private JwtAuthFilter filter;
    private RecordingFilterChain chain;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        chain = new RecordingFilterChain();
    }

    @Test
    @DisplayName("§6 missing token → 401 AUTH_INVALID_TOKEN (no body, chain continues)")
    void missingTokenLeavesChainIntact() throws Exception {
        filter = filterWith(new StaticJwtDecoder(c -> validAccessJwt()), AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        // No Bearer header → filter is a no-op; entry point will handle 401.
        assertThat(chain.invoked).isTrue();
        assertThat(resp.getStatus()).isEqualTo(200);  // filter did not write
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("§6 malformed bearer token → 401 AUTH_INVALID_TOKEN, chain not invoked")
    void malformedTokenRejected() throws Exception {
        filter = filterWith(c -> { throw new BadJwtException("malformed"); }, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer junk");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(401);
        assertThat(errorCode(resp)).isEqualTo("AUTH_INVALID_TOKEN");
        assertThat(chain.invoked).isFalse();
    }

    @Test
    @DisplayName("§6 token_type != access → 401 AUTH_INVALID_TOKEN")
    void refreshTokenRejected() throws Exception {
        Jwt refresh = baseJwt(c -> c.claim("token_type", "refresh"));
        filter = filterWith(c -> refresh, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer whatever");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(401);
        assertThat(errorCode(resp)).isEqualTo("AUTH_INVALID_TOKEN");
        assertThat(chain.invoked).isFalse();
    }

    @Test
    @DisplayName("§6 signature failure → 401 AUTH_INVALID_TOKEN")
    void signatureFailureRejected() throws Exception {
        filter = filterWith(c -> { throw new BadJwtException("signature mismatch"); },
                AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer signed-by-attacker");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(401);
        assertThat(errorCode(resp)).isEqualTo("AUTH_INVALID_TOKEN");
    }

    @Test
    @DisplayName("§6 exp expired → 401 AUTH_INVALID_TOKEN (JwtException family)")
    void expiredTokenRejected() throws Exception {
        filter = filterWith(c -> { throw new JwtException("token expired at ..."); },
                AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer expired");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(401);
        assertThat(errorCode(resp)).isEqualTo("AUTH_INVALID_TOKEN");
    }

    @Test
    @DisplayName("§6 missing agenticorcha scope → 403 AUTH_FORBIDDEN")
    void missingProductScopeRejected() throws Exception {
        Jwt jwt = baseJwt(c -> c.claim("product_scopes", List.of("datacognis")));
        filter = filterWith(c -> jwt, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer tok");
        req.addHeader("X-Tenant-Id", "t-1");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(403);
        assertThat(errorCode(resp)).isEqualTo("AUTH_FORBIDDEN");
        assertThat(errorMessage(resp)).contains("agenticorcha");
        assertThat(chain.invoked).isFalse();
    }

    @Test
    @DisplayName("§6 /api/v1/me without agenticorcha scope → allowed (读自己身份不该被产品权限卡住)")
    void meEndpointExemptFromProductScope() throws Exception {
        Jwt jwt = baseJwt(c -> c.claim("product_scopes", List.of("datacognis")));
        filter = filterWith(c -> jwt, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/me");
        req.addHeader("Authorization", "Bearer tok");
        req.addHeader("X-Tenant-Id", "t-1");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(200);
        assertThat(chain.invoked).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test
    @DisplayName("§6 tenant_id == null → 403 AUTH_FORBIDDEN")
    void nullTenantIdRejected() throws Exception {
        Jwt jwt = baseJwt(c -> c.claim("tenant_id", null));
        filter = filterWith(c -> jwt, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer tok");
        req.addHeader("X-Tenant-Id", "t-1");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(403);
        assertThat(errorCode(resp)).isEqualTo("AUTH_FORBIDDEN");
        assertThat(errorMessage(resp)).contains("tenant_id");
    }

    @Test
    @DisplayName("§7 X-Tenant-Id mismatch → 403 TENANT_MISMATCH")
    void tenantIdHeaderMismatchRejected() throws Exception {
        Jwt jwt = validAccessJwt();
        filter = filterWith(c -> jwt, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer tok");
        req.addHeader("X-Tenant-Id", "wrong-tenant");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(403);
        assertThat(errorCode(resp)).isEqualTo("TENANT_MISMATCH");
        assertThat(errorMessage(resp)).contains("X-Tenant-Id");
    }

    @Test
    @DisplayName("§6 unknown platform_role → 403 AUTH_FORBIDDEN")
    void unknownPlatformRoleRejected() throws Exception {
        Jwt jwt = baseJwt(c -> c.claim("platform_roles", List.of("platform_evil")));
        filter = filterWith(c -> jwt, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer tok");
        req.addHeader("X-Tenant-Id", "t-1");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(403);
        assertThat(errorCode(resp)).isEqualTo("AUTH_FORBIDDEN");
        assertThat(errorMessage(resp)).contains("platform_role");
    }

    @Test
    @DisplayName("§7 cookie SSO 缺 X-Tenant-Id → 回退用 JWT 里的 tenant_id(有意偏离 §7.3)")
    void tenantIdHeaderMissingFallsBackToJwtTenantForCookieSso() throws Exception {
        Jwt jwt = validAccessJwt();
        filter = filterWith(c -> jwt, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        // 浏览器 SSO:fip_access_token 是 HttpOnly,SPA 读不到,自然也拼不出 X-Tenant-Id
        req.setCookies(new jakarta.servlet.http.Cookie("fip_access_token", "cookie-tok"));
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        // 控制台走 cookie SSO,header 缺失不报错;租户取自已验签的 token。
        assertThat(chain.invoked).isTrue();
        assertThat(resp.getStatus()).isEqualTo(200);
        UserPrincipal p = (UserPrincipal) SecurityContextHolder.getContext()
                .getAuthentication().getPrincipal();
        assertThat(p.tenantId()).isEqualTo("t-1");
    }

    @Test
    @DisplayName("§6 Bearer 调用缺 X-Tenant-Id → 403 AUTH_FORBIDDEN(程序化调用必须显式声明租户)")
    void tenantIdHeaderMissingIsRejectedForBearerCaller() throws Exception {
        Jwt jwt = validAccessJwt();
        filter = filterWith(c -> jwt, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer tok");
        // no X-Tenant-Id
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(chain.invoked).isFalse();
        assertThat(resp.getStatus()).isEqualTo(403);
        assertThat(errorCode(resp)).isEqualTo("AUTH_FORBIDDEN");
        assertThat(errorMessage(resp)).contains("X-Tenant-Id");
    }

    @Test
    @DisplayName("§22 service principal → 403 AUTH_FORBIDDEN (控制台只服务自然人)")
    void servicePrincipalRejected() throws Exception {
        Jwt jwt = baseJwt(c -> c
                .claim("principal_type", "service")
                .claim("service_name", "decisionops")
                .claim("user_id", null)
                .claim("roles", List.of()));
        filter = filterWith(c -> jwt, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer tok");
        req.addHeader("X-Tenant-Id", "t-1");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(403);
        assertThat(errorCode(resp)).isEqualTo("AUTH_FORBIDDEN");
        assertThat(errorMessage(resp)).contains("user principal");
        assertThat(chain.invoked).isFalse();
    }

    @Test
    @DisplayName("user principal requires user_id and no service_name")
    void malformedUserPrincipalRejected() throws Exception {
        Jwt jwt = baseJwt(c -> c
                .claim("principal_type", "user")
                .claim("service_name", "decisionops")
                .claim("user_id", null));
        filter = filterWith(c -> jwt, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer tok");
        req.addHeader("X-Tenant-Id", "t-1");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(resp.getStatus()).isEqualTo(403);
        assertThat(errorCode(resp)).isEqualTo("AUTH_FORBIDDEN");
        assertThat(errorMessage(resp)).contains("user principal");
        assertThat(chain.invoked).isFalse();
    }

    @Test
    @DisplayName("Happy path: valid JWT binds UserPrincipal + authorities and continues chain")
    void validJwtBindsPrincipal() throws Exception {
        Jwt jwt = validAccessJwt();
        filter = filterWith(c -> jwt, AuthMode.JWT);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer tok");
        req.addHeader("X-Tenant-Id", "t-1");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(chain.invoked).isTrue();
        assertThat(resp.getStatus()).isEqualTo(200);
        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.getPrincipal()).isInstanceOf(UserPrincipal.class);
        UserPrincipal p = (UserPrincipal) auth.getPrincipal();
        assertThat(p.userId()).isEqualTo("u-1");
        assertThat(p.tenantId()).isEqualTo("t-1");
        assertThat(p.source()).isEqualTo("JWT");
        assertThat(p.authorities())
                .extracting(a -> a.getAuthority())
                .contains("ROLE_admin", "ROLE_platform_admin");
    }

    @Test
    @DisplayName("MOCK auth mode → filter is a no-op (AuthModeResolveFilter handles it)")
    void mockModeSkipsJwtProcessing() throws Exception {
        filter = filterWith(c -> { throw new AssertionError("must not be called"); },
                AuthMode.MOCK);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/users");
        req.addHeader("Authorization", "Bearer whatever");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, chain);

        assertThat(chain.invoked).isTrue();
        assertThat(resp.getStatus()).isEqualTo(200);
    }

    // --- helpers ---

    private JwtAuthFilter filterWith(JwtDecoder decoder, AuthMode mode) {
        // AuthModeResolver constructor requires the property value.
        // We pick the right property string per mode.
        String raw = switch (mode) {
            case JWT -> "JWT";
            case MOCK -> "MOCK";
        };
        return new JwtAuthFilter(decoder, new AuthModeResolver(raw));
    }

    private static Jwt validAccessJwt() {
        return baseJwt(c -> {});
    }

    private static Jwt baseJwt(java.util.function.Consumer<Jwt.Builder> customize) {
        Jwt.Builder b = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .issuedAt(Instant.now().minusSeconds(10))
                .expiresAt(Instant.now().plusSeconds(600))
                .claim("iss", "https://account.fipai.cn")
                .claim("aud", "fip-api")
                .claim("token_type", "access")
                .claim("jti", "test-jti")
                .claim("principal_type", "user")
                .claim("service_name", null)
                .claim("user_id", "u-1")
                .claim("tenant_id", "t-1")
                .claim("product_scopes", List.of("agenticorcha"))
                .claim("roles", List.of("admin"))
                .claim("platform_roles", List.of("platform_admin"));
        customize.accept(b);
        return b.build();
    }

    private static String errorCode(MockHttpServletResponse resp) throws Exception {
        return MAPPER.readTree(resp.getContentAsString()).get("errorCode").asText();
    }

    private static String errorMessage(MockHttpServletResponse resp) throws Exception {
        return MAPPER.readTree(resp.getContentAsString()).get("errorMessage").asText();
    }

    /** Captures whether the chain was invoked and lets us assert side effects. */
    private static final class RecordingFilterChain implements FilterChain {
        boolean invoked;

        @Override
        public void doFilter(jakarta.servlet.ServletRequest request,
                             jakarta.servlet.ServletResponse response) {
            invoked = true;
        }
    }

    /** Minimal {@link JwtDecoder} that returns whatever the function produces. */
    @FunctionalInterface
    private interface DecoderFunction {
        Jwt decode(Jwt token) throws JwtException;
    }

    private static final class StaticJwtDecoder implements JwtDecoder {
        private final DecoderFunction fn;

        StaticJwtDecoder(DecoderFunction fn) {
            this.fn = fn;
        }

        @Override
        public Jwt decode(String token) throws JwtException {
            // We don't use the real token string; tests don't need real signing.
            // Wrap it in a Jwt so the function signature lines up.
            try {
                return fn.decode(Jwt.withTokenValue(token)
                        .header("alg", "RS256")
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(60))
                        .build());
            } catch (JwtException e) {
                throw e;
            } catch (RuntimeException e) {
                throw e;
            }
        }
    }
}
