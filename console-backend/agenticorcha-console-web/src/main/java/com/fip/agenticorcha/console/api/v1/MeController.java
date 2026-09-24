package com.fip.agenticorcha.console.api.v1;

import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Expose the current authenticated principal to the SPA. Phase 5.A unification:
 * the console SPA's RequireAuth + Topbar call {@code GET /api/v1/me} to resolve
 * identity from the JWT cookie. Returning {@code authenticated: true} lets
 * {@code fetchMe()} return the user; returning the same shape with
 * {@code authenticated: false} would let the SPA bounce to
 * {@code home.fipai.cn/login} uniformly with the other 3 products.
 */
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    @GetMapping
    public Map<String, Object> me(@AuthenticationPrincipal UserPrincipal principal) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (principal == null) {
            body.put("authenticated", false);
            return body;
        }
        body.put("authenticated", true);
        body.put("userId", principal.userId());
        body.put("username", principal.username());
        body.put("name", principal.name());
        body.put("email", principal.email());
        body.put("tenantId", principal.tenantId());
        body.put("platformRoles", principal.platformRoles());
        body.put("avatarUrl", principal.avatarUrl());
        body.put("source", principal.source());
        return body;
    }
}
