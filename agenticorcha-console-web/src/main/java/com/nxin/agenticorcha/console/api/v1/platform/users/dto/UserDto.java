package com.nxin.agenticorcha.console.api.v1.platform.users.dto;

import java.time.Instant;
import java.util.List;

/**
 * Wire contract for {@code /api/v1/users*} — see PHASE6-PLAN §3.3.
 */
public record UserDto(
        String id,
        String username,
        String email,
        List<String> roles,
        String status,
        String tenantId,
        Instant createdAt,
        Instant lastLoginAt
) {
}
