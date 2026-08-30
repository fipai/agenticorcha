package com.nxin.agenticorcha.console.common.principal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class UserPrincipalTest {

    @Test
    @DisplayName("fromJwt extracts all 6 JWT fields and stamps source=JWT")
    void fromJwtExtractsAllFields() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("user_id", "u-123")
                .claim("username", "alice")
                .claim("tenant_id", "tenant-A")
                .claim("roles", List.of("member", "admin"))
                .claim("platform_roles", List.of("platform_admin"))
                .claim("product_scopes", List.of("agenticorcha", "datacognis"))
                .build();

        UserPrincipal p = UserPrincipal.fromJwt(jwt);

        assertThat(p.userId()).isEqualTo("u-123");
        assertThat(p.username()).isEqualTo("alice");
        assertThat(p.tenantId()).isEqualTo("tenant-A");
        assertThat(p.roles()).containsExactlyInAnyOrder("member", "admin");
        assertThat(p.platformRoles()).containsExactly("platform_admin");
        assertThat(p.productScopes()).containsExactlyInAnyOrder("agenticorcha", "datacognis");
        assertThat(p.source()).isEqualTo("JWT");
    }

    @Test
    @DisplayName("fromJwt tolerates null list claims — they become empty sets")
    void fromJwtToleratesNullLists() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("user_id", "u-1")
                .claim("tenant_id", "t-1")
                .build();

        UserPrincipal p = UserPrincipal.fromJwt(jwt);

        assertThat(p.roles()).isEmpty();
        assertThat(p.platformRoles()).isEmpty();
        assertThat(p.productScopes()).isEmpty();
        assertThat(p.source()).isEqualTo("JWT");
    }

    @Test
    @DisplayName("mock(username) returns a dev_admin-shaped principal")
    void mockReturnsDevAdmin() {
        UserPrincipal p = UserPrincipal.mock("dev_user");

        assertThat(p.userId()).isEqualTo("dev_user");
        assertThat(p.username()).isEqualTo("dev_user");
        assertThat(p.tenantId()).isEqualTo("default-tenant");
        assertThat(p.source()).isEqualTo("MOCK");
        assertThat(p.roles()).containsExactly("admin");
        assertThat(p.platformRoles()).containsExactly("platform_admin");
        assertThat(p.productScopes()).containsExactly("agenticorcha");
    }

    @Test
    @DisplayName("mock(null) falls back to dev_admin username")
    void mockFallsBackOnBlankUsername() {
        UserPrincipal p = UserPrincipal.mock(null);
        assertThat(p.username()).isEqualTo("dev_admin");
        assertThat(p.userId()).isEqualTo("dev_admin");
    }

    @Test
    @DisplayName("authorities() emits ROLE_ prefix for both roles and platform_roles")
    void authoritiesFormat() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("user_id", "u")
                .claim("tenant_id", "t")
                .claim("roles", List.of("admin", "owner"))
                .claim("platform_roles", List.of("platform_admin"))
                .build();

        UserPrincipal p = UserPrincipal.fromJwt(jwt);

        assertThat(p.authorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder(
                        "ROLE_admin",
                        "ROLE_owner",
                        "ROLE_platform_admin");
    }

    @Test
    @DisplayName("authorities() ignores null/blank role entries")
    void authoritiesSkipsBlank() {
        java.util.List<String> roles = new java.util.ArrayList<>();
        roles.add("admin");
        roles.add(null);
        roles.add("");
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("user_id", "u")
                .claim("tenant_id", "t")
                .claim("roles", roles)
                .build();

        UserPrincipal p = UserPrincipal.fromJwt(jwt);

        assertThat(p.authorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_admin");
    }

    @Test
    @DisplayName("hasProductScope returns true only for granted scopes")
    void hasProductScope() {
        UserPrincipal p = UserPrincipal.fromJwt(Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("user_id", "u")
                .claim("tenant_id", "t")
                .claim("product_scopes", List.of("agenticorcha"))
                .build());

        assertThat(p.hasProductScope("agenticorcha")).isTrue();
        assertThat(p.hasProductScope("datacognis")).isFalse();
        assertThat(p.hasProductScope(null)).isFalse();
    }
}