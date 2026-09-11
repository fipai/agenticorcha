package com.fip.agenticorcha.console.api.v1.admin;

import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipAdminClient;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Bridge for fip's admin operations.
 *
 * <p>Forwards to Unified Gateway's {@code /api/admin/*} proxy endpoints,
 * which in turn reach the Agent Gateway ({@ :8081}) for
 * {@code reload-config} and {@code drain}/{@code drain/start,stop,status}.
 *
 * <p>Console-side wiring: each call goes through {@link FipAdminClient}
 * (breaker {@code fip-unified}, {@code X-Internal-Token} auto-injected
 * by {@code InternalTokenInterceptor}). Failures surface as
 * {@link com.fip.agenticorcha.console.common.error.ErrorCode#FIP_UNREACHABLE}.
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('admin','owner')")
public class AdminController {

    private final FipAdminClient fipAdminClient;

    /**
     * POST /api/v1/admin/reload-config — ask the Agent Gateway to reload
     * its config (skills, models, prompts). Returns the reload summary
     * (e.g., {@code {stateless_users, skills:[...]}}).
     */
    @PostMapping("/reload-config")
    public Map<String, Object> reloadConfig(
            @AuthenticationPrincipal UserPrincipal principal) {
        return fipAdminClient.reloadConfig();
    }

    @PostMapping("/drain/start")
    public Map<String, Object> drainStart(
            @AuthenticationPrincipal UserPrincipal principal) {
        return fipAdminClient.drainStart();
    }

    @PostMapping("/drain/stop")
    public Map<String, Object> drainStop(
            @AuthenticationPrincipal UserPrincipal principal) {
        return fipAdminClient.drainStop();
    }

    @GetMapping("/drain/status")
    public Map<String, Object> drainStatus(
            @AuthenticationPrincipal UserPrincipal principal) {
        return fipAdminClient.drainStatus();
    }
}