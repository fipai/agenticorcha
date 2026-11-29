package com.fip.agenticorcha.console.config;

import com.fip.agenticorcha.console.common.auth.AuthModeResolver;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.error.ErrorResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Business-layer JWT validator per FIP JWT Claims v1 §5.2.
 *
 * <p>Order of checks (any failure short-circuits):
 * <ol>
 *   <li>Framework already validated: signature, {@code exp}, {@code iss}, {@code aud},
 *       and {@code product_scopes} presence. If those fail we get a
 *       {@link BadJwtException} → 401 {@code AUTH_INVALID_TOKEN}.</li>
 *   <li>{@code token_type == "access"} — refresh tokens are not accepted here.</li>
 *   <li>{@code product_scopes} contains {@code agenticorcha}.</li>
 *   <li>{@code tenant_id} non-blank.</li>
 *   <li>{@code X-Tenant-Id} header matches JWT's {@code tenant_id}.</li>
 *   <li>{@code platform_roles} whitelist (Phase 1: {@code platform_admin} only).</li>
 * </ol>
 *
 * <p>If {@link com.fip.agenticorcha.console.common.auth.AuthMode} is
 * {@code MOCK}, this filter is a no-op — {@code AuthModeResolveFilter} handles it.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class JwtAuthFilter extends OncePerRequestFilter {

    static final String PRODUCT_SCOPE_REQUIRED = "agenticorcha";
    static final String TOKEN_TYPE_ACCESS = "access";
    static final String TENANT_ID_HEADER = "X-Tenant-Id";

    private static final Set<String> ALLOWED_PLATFORM_ROLES = Set.of("platform_admin");

    private final JwtDecoder jwtDecoder;
    private final AuthModeResolver authModeResolver;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        // If a prior filter (AuthModeResolveFilter) has already populated the
        // security context, this filter has nothing to do.
        if (SecurityContextHolder.getContext().getAuthentication() != null) {
            chain.doFilter(request, response);
            return;
        }
        // In MOCK mode AuthModeResolveFilter handles principals; JwtAuthFilter must
        // not try to decode fake tokens.
        if (authModeResolver.currentMode() == com.fip.agenticorcha.console.common.auth.AuthMode.MOCK) {
            chain.doFilter(request, response);
            return;
        }

        ExtractedToken extracted = extractToken(request);
        if (extracted == null) {
            // No token: leave context empty; Spring Security entry point will return 401.
            chain.doFilter(request, response);
            return;
        }
        String token = extracted.token();

        Jwt jwt;
        try {
            jwt = jwtDecoder.decode(token);
        } catch (JwtException ex) {
            log.debug("JWT decode failure: {}", ex.getMessage());
            SecurityContextHolder.clearContext();
            ErrorResponse.of(request, ErrorCode.AUTH_INVALID_TOKEN, "invalid or expired token")
                    .writeTo(response);
            return;
        }

        try {
            validateBusinessClaims(request, jwt, extracted.fromCookie());
        } catch (BizException ex) {
            SecurityContextHolder.clearContext();
            ErrorResponse.of(request, ex.getCode(), ex.getMessage()).writeTo(response);
            return;
        }

        UserPrincipal principal = UserPrincipal.fromJwt(jwt);
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, token, principal.authorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        chain.doFilter(request, response);
    }

    private void validateBusinessClaims(HttpServletRequest request, Jwt jwt, boolean fromCookie) {
        String tokenType = jwt.getClaimAsString("token_type");
        if (!TOKEN_TYPE_ACCESS.equals(tokenType)) {
            throw new BizException(ErrorCode.AUTH_INVALID_TOKEN,
                    "token_type must be access, got: " + tokenType);
        }

        // 控制台只服务自然人用户:服务主体(service principal)没有 user 身份,
        // 不能借服务 token 进管理面。
        String principalType = jwt.getClaimAsString("principal_type");
        String userId = jwt.getClaimAsString("user_id");
        String serviceName = jwt.getClaimAsString("service_name");
        if (!"user".equals(principalType)
                || userId == null
                || userId.isBlank()
                || (serviceName != null && !serviceName.isBlank())) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN,
                    "a valid user principal is required");
        }

        // /api/v1/me 是用户读自己身份(topbar 用),不该被 product scope 卡住 ——
        // 已登录但没 console 权限的用户也应该能看到自己的名字/退出。
        // 其余业务 endpoint 仍然要求 product_scopes 含 'agenticorcha'。
        // (DecisionOps / DataCognis / Gateway 都有这条豁免,Console 之前漏了:
        //  生产实测无 agenticorcha 权限的账号打 /api/v1/me → 403,顶栏读不到名字。)
        boolean isMeEndpoint = "/api/v1/me".equals(request.getRequestURI());
        if (!isMeEndpoint) {
            List<String> scopes = jwt.getClaimAsStringList("product_scopes");
            if (scopes == null || !scopes.contains(PRODUCT_SCOPE_REQUIRED)) {
                throw new BizException(ErrorCode.AUTH_FORBIDDEN,
                        "missing product scope: " + PRODUCT_SCOPE_REQUIRED);
            }
        }

        String tenantId = jwt.getClaimAsString("tenant_id");
        if (tenantId == null || tenantId.isBlank()) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN,
                    "tenant_id required for protected API");
        }

        String headerTenantId = request.getHeader(TENANT_ID_HEADER);
        if (headerTenantId == null || headerTenantId.isBlank()) {
            if (fromCookie) {
                // 控制台走 cookie SSO（fip_access_token 是 HttpOnly，浏览器自动带，
                // SPA 读不到 JWT，也就无从自己拼 X-Tenant-Id）—— 缺 header 时用
                // JWT 自己声明的 tenant_id（token 已验签，信任的是 token 不是客户端传值）。
                // 这是对 08Contract/ARCHITECTURE.md §7.3「缺 header → 400」的有意偏离，
                // 已在 docs/ARCHITECTURE.md §17 记录。
                headerTenantId = tenantId;
            } else {
                // 程序化调用（Authorization: Bearer）必须显式声明租户上下文。
                throw new BizException(ErrorCode.AUTH_FORBIDDEN,
                        "X-Tenant-Id header required for protected API");
            }
        }
        if (!headerTenantId.equals(tenantId)) {
            throw new BizException(ErrorCode.TENANT_MISMATCH,
                    "X-Tenant-Id header mismatch with JWT tenant_id");
        }

        List<String> platformRoles = jwt.getClaimAsStringList("platform_roles");
        if (platformRoles != null && !platformRoles.isEmpty()) {
            for (String role : platformRoles) {
                if (role != null && !ALLOWED_PLATFORM_ROLES.contains(role)) {
                    throw new BizException(ErrorCode.AUTH_FORBIDDEN,
                            "unknown platform_role: " + role);
                }
            }
        }
    }

    /** token 来源：Bearer 头 or cookie。cookie 来源走浏览器 SSO,租户头可回退。 */
    private record ExtractedToken(String token, boolean fromCookie) {}

    private static ExtractedToken extractToken(HttpServletRequest request) {
        // Phase 5.A: 跨子域 cookie SSO. 07Account 已经在 Set-Cookie 里下发了
        // fip_access_token=...; Domain=.fipai.cn, 浏览器自动带, 但 Java Servlet
        // 不会自动把 cookie 转成 Authorization header. 跟 Python 那边的
        // _AuthMiddleware (gateway/unified_main.py:327-340) 对齐: header 缺失时
        // 回退到 cookie, 后续 JwtDecoder / validateBusinessClaims 不变.
        // 不动 Authorization header 优先级 — header 优先于 cookie.
        String header = request.getHeader("Authorization");
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String token = header.substring(7).trim();
            if (!token.isEmpty()) return new ExtractedToken(token, false);
        }
        if (request.getCookies() != null) {
            for (jakarta.servlet.http.Cookie c : request.getCookies()) {
                if ("fip_access_token".equals(c.getName())) {
                    String v = c.getValue();
                    return (v == null || v.isEmpty()) ? null : new ExtractedToken(v, true);
                }
            }
        }
        return null;
    }
}
