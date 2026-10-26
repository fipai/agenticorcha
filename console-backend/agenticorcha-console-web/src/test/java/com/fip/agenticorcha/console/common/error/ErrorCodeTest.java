package com.fip.agenticorcha.console.common.error;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorCodeTest {

    @Test
    void validationErrorIs400() {
        assertThat(ErrorCode.VALIDATION_ERROR.getHttpStatus()).isEqualTo(400);
        assertThat(ErrorCode.VALIDATION_ERROR.getCode()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void authInvalidTokenIs401() {
        assertThat(ErrorCode.AUTH_INVALID_TOKEN.getHttpStatus()).isEqualTo(401);
        assertThat(ErrorCode.AUTH_INVALID_TOKEN.getCode()).isEqualTo("AUTH_INVALID_TOKEN");
        assertThat(ErrorCode.AUTH_INVALID_TOKEN.getMessage())
                .isEqualTo("Token is invalid or expired");
    }

    @Test
    void authForbiddenIs403() {
        assertThat(ErrorCode.AUTH_FORBIDDEN.getHttpStatus()).isEqualTo(403);
        assertThat(ErrorCode.AUTH_FORBIDDEN.getCode()).isEqualTo("AUTH_FORBIDDEN");
    }

    @Test
    void resourceNotFoundIs404() {
        assertThat(ErrorCode.RESOURCE_NOT_FOUND.getHttpStatus()).isEqualTo(404);
        assertThat(ErrorCode.RESOURCE_NOT_FOUND.getCode()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void resourceConflictIs409() {
        assertThat(ErrorCode.RESOURCE_CONFLICT.getHttpStatus()).isEqualTo(409);
    }

    @Test
    void rateLimitedIs429() {
        assertThat(ErrorCode.RATE_LIMITED.getHttpStatus()).isEqualTo(429);
    }

    @Test
    void fipUnreachableIs502() {
        assertThat(ErrorCode.FIP_UNREACHABLE.getHttpStatus()).isEqualTo(502);
        assertThat(ErrorCode.FIP_UNREACHABLE.getMessage()).isEqualTo("fip_platform unreachable");
    }

    @Test
    void internalErrorIs500() {
        assertThat(ErrorCode.INTERNAL_ERROR.getHttpStatus()).isEqualTo(500);
    }

    @Test
    void allCodesExposeNonNullMessage() {
        for (ErrorCode code : ErrorCode.values()) {
            assertThat(code.getMessage()).isNotBlank();
        }
    }

    @Test
    void tenantHeaderRequiredIs400() {
        assertThat(ErrorCode.TENANT_HEADER_REQUIRED.getHttpStatus()).isEqualTo(400);
        assertThat(ErrorCode.TENANT_HEADER_REQUIRED.getCode()).isEqualTo("TENANT_HEADER_REQUIRED");
    }

    @Test
    void tenantMismatchIs403() {
        assertThat(ErrorCode.TENANT_MISMATCH.getHttpStatus()).isEqualTo(403);
        assertThat(ErrorCode.TENANT_MISMATCH.getCode()).isEqualTo("TENANT_MISMATCH");
    }

    @Test
    void codeCountIs10() {
        assertThat(ErrorCode.values()).hasSize(10);
    }

    @Test
    void httpStatusAliasMatchesGetter() {
        for (ErrorCode code : ErrorCode.values()) {
            assertThat(code.httpStatus()).isEqualTo(code.getHttpStatus());
        }
    }
}