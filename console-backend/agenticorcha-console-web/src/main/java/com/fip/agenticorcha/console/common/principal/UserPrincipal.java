package com.fip.agenticorcha.console.common.principal;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The principal carried in the {@link org.springframework.security.core.context.SecurityContext}
 * for every authenticated request in AgenticOrchaConsole.
 *
 * <p>Mapped 1:1 with FIP JWT Claims v1 (§5.3 of {@code JWT-CLAIMS-SPEC-v1.md}):
 * <ul>
 *   <li>{@code user_id} → {@link #userId} (NOT {@code sub} — that is the JWT subject)</li>
 *   <li>{@code username} → {@link #username} (display only — never use for authorization)</li>
 *   <li>{@code tenant_id} → {@link #tenantId} (current tenant only)</li>
 *   <li>{@code roles} → {@link #roles} (scoped to current {@code tenant_id})</li>
 *   <li>{@code platform_roles} → {@link #platformRoles}</li>
 *   <li>{@code product_scopes} → {@link #productScopes}</li>
 *   <li>{@code source} → {@link #source} ("JWT" or "MOCK")</li>
 * </ul>
 *
 * <p>{@link #authorities()} emits ROLE_ prefixed authorities for both tenant
 * roles ({@code ROLE_member}) and platform roles ({@code ROLE_platform_admin}),
 * matching the convention Spring Security's {@code hasRole(...)} expects.
 */
public record UserPrincipal(
        String userId,
        String username,
        String tenantId,
        String tenantUuid,
        Set<String> roles,
        Set<String> platformRoles,
        Set<String> productScopes,
        String source,
        String name,
        String email,
        String avatarUrl) {

    public static final String SOURCE_JWT = "JWT";
    public static final String SOURCE_MOCK = "MOCK";

    public UserPrincipal {
        roles = roles != null ? Set.copyOf(roles) : Set.of();
        platformRoles = platformRoles != null ? Set.copyOf(platformRoles) : Set.of();
        productScopes = productScopes != null ? Set.copyOf(productScopes) : Set.of();
        name = name == null ? "" : name;
        email = email == null ? "" : email;
        avatarUrl = avatarUrl == null ? "" : avatarUrl;
    }

    /** Backward-compatible constructor for existing console tests and callers. */
    public UserPrincipal(String userId, String username, String tenantId,
                         Set<String> roles, Set<String> platformRoles,
                         Set<String> productScopes, String source,
                         String name, String email, String avatarUrl) {
        this(userId, username, tenantId, null, roles, platformRoles, productScopes,
                source, name, email, avatarUrl);
    }

    /**
     * Build a {@link UserPrincipal} from a decoded FIP JWT. {@code null} claims
     * become empty sets; only {@code user_id}, {@code tenant_id} (validated
     * upstream) and {@code source="JWT"} are required.
     */
    public static UserPrincipal fromJwt(Jwt jwt) {
        return new UserPrincipal(
                jwt.getClaimAsString("user_id"),
                jwt.getClaimAsString("username"),
                jwt.getClaimAsString("tenant_id"),
                jwt.getClaimAsString("tenant_uuid"),
                filteredSet(jwt.getClaimAsStringList("roles")),
                filteredSet(jwt.getClaimAsStringList("platform_roles")),
                filteredSet(jwt.getClaimAsStringList("product_scopes")),
                SOURCE_JWT,
                jwt.getClaimAsString("name"),
                jwt.getClaimAsString("email"),
                jwt.getClaimAsString("avatar_url"));
    }

    /**
     * Build a development-mode principal. The default mock user has
     * {@code platform_admin} so all {@code @PreAuthorize} checks pass.
     */
    public static UserPrincipal mock(String username) {
        String safe = (username == null || username.isBlank()) ? "dev_admin" : username;
        return new UserPrincipal(
                safe,
                safe,
                "default-tenant",
                Set.of("admin"),
                Set.of("platform_admin"),
                Set.of("agenticorcha"),
                SOURCE_MOCK,
                safe,
                "",
                "");
    }

    public Collection<GrantedAuthority> authorities() {
        Set<GrantedAuthority> out = new HashSet<>();
        for (String r : roles) {
            if (r != null && !r.isBlank()) {
                out.add(new SimpleGrantedAuthority("ROLE_" + r));
            }
        }
        for (String pr : platformRoles) {
            if (pr != null && !pr.isBlank()) {
                out.add(new SimpleGrantedAuthority("ROLE_" + pr));
            }
        }
        return out;
    }

    public boolean hasProductScope(String scope) {
        return scope != null && productScopes.contains(scope);
    }

    private static List<String> nullableList(List<String> list) {
        return list == null ? Collections.emptyList() : list;
    }

    private static Set<String> filteredSet(List<String> list) {
        Set<String> out = new HashSet<>();
        if (list == null) {
            return out;
        }
        for (String s : list) {
            if (s != null && !s.isBlank()) {
                out.add(s);
            }
        }
        return out;
    }
}
