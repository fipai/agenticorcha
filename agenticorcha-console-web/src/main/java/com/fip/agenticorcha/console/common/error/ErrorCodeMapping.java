package com.nxin.agenticorcha.console.common.error;

import java.util.Set;

/**
 * Maps fip_platform error codes / HTTP statuses to AgenticOrchaConsole
 * {@link ErrorCode} values per INTEGRATION-CONTRACT §3.3.
 */
public final class ErrorCodeMapping {

    private static final Set<String> FIP_AUTH_CODES = Set.of(
            "UNAUTHORIZED", "TOKEN_EXPIRED", "TOKEN_INVALID", "AUTH_REQUIRED"
    );
    private static final Set<String> FIP_FORBIDDEN_CODES = Set.of(
            "FORBIDDEN", "PERMISSION_DENIED", "ACCESS_DENIED"
    );
    private static final Set<String> FIP_NOT_FOUND_CODES = Set.of(
            "NOT_FOUND", "RESOURCE_NOT_FOUND"
    );
    private static final Set<String> FIP_CONFLICT_CODES = Set.of(
            "CONFLICT", "DUPLICATE", "ALREADY_EXISTS"
    );
    private static final Set<String> FIP_RATE_LIMITED_CODES = Set.of(
            "RATE_LIMITED", "TOO_MANY_REQUESTS"
    );

    private ErrorCodeMapping() {
    }

    public static ErrorCode fromFipHttpStatus(int http, String fipCode) {
        if (http >= 500) {
            return ErrorCode.FIP_UNREACHABLE;
        }
        if (http == 400) {
            return ErrorCode.VALIDATION_ERROR;
        }
        if (http == 401 || (fipCode != null && FIP_AUTH_CODES.contains(fipCode))) {
            return ErrorCode.AUTH_INVALID_TOKEN;
        }
        if (http == 403 || (fipCode != null && FIP_FORBIDDEN_CODES.contains(fipCode))) {
            return ErrorCode.AUTH_FORBIDDEN;
        }
        if (http == 404 || (fipCode != null && FIP_NOT_FOUND_CODES.contains(fipCode))) {
            return ErrorCode.RESOURCE_NOT_FOUND;
        }
        if (http == 409 || (fipCode != null && FIP_CONFLICT_CODES.contains(fipCode))) {
            return ErrorCode.RESOURCE_CONFLICT;
        }
        if (http == 429 || (fipCode != null && FIP_RATE_LIMITED_CODES.contains(fipCode))) {
            return ErrorCode.RATE_LIMITED;
        }
        return ErrorCode.INTERNAL_ERROR;
    }
}