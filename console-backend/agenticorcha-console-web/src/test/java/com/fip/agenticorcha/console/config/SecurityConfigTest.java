package com.fip.agenticorcha.console.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SecurityConfigTest {

    @Test
    void legacyAuthenticationAndPermissionEndpointsAreNotPublic() {
        assertThat(SecurityConfig.PUBLIC_PATHS)
                .doesNotContain("/login", "/getRouters", "/api/admin/v1/permission/list/check");
    }
}
