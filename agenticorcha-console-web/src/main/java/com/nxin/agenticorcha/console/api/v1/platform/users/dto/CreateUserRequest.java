package com.nxin.agenticorcha.console.api.v1.platform.users.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * Request body for {@code POST /api/v1/users} and {@code PUT /api/v1/users/{id}}.
 */
public record CreateUserRequest(
        @NotBlank String username,
        String email,
        List<String> roles,
        String status
) {
}
