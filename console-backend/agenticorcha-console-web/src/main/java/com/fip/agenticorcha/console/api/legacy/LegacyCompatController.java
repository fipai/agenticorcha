package com.fip.agenticorcha.console.api.legacy;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dev-only compatibility stubs for the legacy chat-service endpoints that the
 * frontend still calls from {@code src/store/modules/permission.js} and
 * {@code src/api/login.js}.
 *
 * <p>The frontend was built against ruoyi-style chat-service paths
 * ({@code /login}, {@code /getRouters}, {@code /api/admin/v1/permission/list/check}).
 * Those endpoints do not exist on AgenticOrchaConsole, but they must respond
 * with the ruoyi envelope ({@code {code:0, msg, data}}) so the router guard
 * in {@code src/permission.js} resolves without redirecting to CAS.
 *
 * <p>The real AgenticOrchaConsole menu is hardcoded in
 * {@code src/views/agenticorcha-console/config/menu.ts} and loaded via the
 * static route table — these stubs do not drive the menu. They exist purely
 * to short-circuit the legacy permission boot path during local dev.
 *
 * <p>These endpoints are NOT part of the {@code /api/v1} contract and are
 * explicitly excluded from the OpenAPI snapshot. They must never be relied
 * on for production routing decisions.
 */
@RestController
public class LegacyCompatController {

    /**
     * POST /login — accepts any credentials and returns a mock token. The
     * frontend's request interceptor treats {@code code === 0} as success
     * and reads the {@code token} field at the top level of the response body.
     */
    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody(required = false) Map<String, Object> body) {
        String username = body == null || body.get("username") == null
                ? "dev_admin"
                : body.get("username").toString();
        String token = "mock-" + username + "-" + UUID.randomUUID();
        return Map.of(
                "code", 0,
                "msg", "操作成功",
                "token", token,
                "userId", 1,
                "username", username
        );
    }

    /**
     * GET /getRouters — defensive stub. The current frontend never consumes
     * the response (it goes through {@code permissionList()} instead), but
     * {@code src/api/menu.js#getRouters} still wires the call.
     */
    @GetMapping("/getRouters")
    public Map<String, Object> getRouters() {
        return Map.of(
                "code", 0,
                "msg", "操作成功",
                "data", List.of()
        );
    }

    /**
     * GET /api/admin/v1/permission/list/check — the load-bearing stub.
     * {@code src/store/modules/permission.js#generateRoutes} consumes this
     * response: it reads {@code res.data.menus} and {@code res.data.permissions}.
     * Returning empty menus is safe because the workbench routes are
     * hardcoded in {@code src/router/index.ts}.
     */
    @GetMapping("/api/admin/v1/permission/list/check")
    public Map<String, Object> permissionListCheck() {
        Map<String, Object> data = Map.of(
                "menus", List.of(),
                "permissions", List.of("*:*:*")
        );
        return Map.of(
                "code", 0,
                "msg", "操作成功",
                "data", data
        );
    }
}
