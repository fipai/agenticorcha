package com.fip.agenticorcha.console.common.error;

/**
 * Phase 1 error codes (EPIC-4 aligned, per AGENTICORCHA-CONSOLE-PHASE1-PLAN §5.2).
 *
 * <p>Each code carries the HTTP status to return and a stable machine-readable
 * identifier surfaced in the {@link ErrorResponse#errorCode()} field.
 */
public enum ErrorCode {
    VALIDATION_ERROR(400, "VALIDATION_ERROR", "Parameter validation failed"),
    AUTH_INVALID_TOKEN(401, "AUTH_INVALID_TOKEN", "Token is invalid or expired"),
    AUTH_FORBIDDEN(403, "AUTH_FORBIDDEN", "Access denied"),
    // 契约口径（08Contract/ARCHITECTURE.md §7.3）：缺 tenant header 是"客户端没给
    // 上下文"→ 400；header 与 JWT 不一致才是"身份没权限"→ 403。
    TENANT_HEADER_REQUIRED(400, "TENANT_HEADER_REQUIRED", "X-Tenant-Id header required for protected API"),
    TENANT_MISMATCH(403, "TENANT_MISMATCH", "X-Tenant-Id header mismatch with JWT tenant_id"),
    RESOURCE_NOT_FOUND(404, "RESOURCE_NOT_FOUND", "Resource not found"),
    RESOURCE_CONFLICT(409, "RESOURCE_CONFLICT", "Resource conflict"),
    RATE_LIMITED(429, "RATE_LIMITED", "Too many requests"),
    FIP_UNREACHABLE(502, "FIP_UNREACHABLE", "fip_platform unreachable"),
    INTERNAL_ERROR(500, "INTERNAL_ERROR", "Internal server error");

    private final int httpStatus;
    private final String code;
    private final String message;

    ErrorCode(int httpStatus, String code, String message) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.message = message;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    /**
     * Alias for {@link #getHttpStatus()} kept for cross-subagent compatibility
     * with the scaffold stub.
     */
    public int httpStatus() {
        return httpStatus;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}