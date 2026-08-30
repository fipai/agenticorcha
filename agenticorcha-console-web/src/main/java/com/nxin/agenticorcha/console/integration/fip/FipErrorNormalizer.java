package com.nxin.agenticorcha.console.integration.fip;

import com.nxin.agenticorcha.console.common.error.ErrorCode;
import org.springframework.stereotype.Component;

@Component
public class FipErrorNormalizer {

    public ErrorCode normalize(int httpStatus, String fipMsg) {
        return switch (httpStatus) {
            case 400 -> ErrorCode.VALIDATION_ERROR;
            case 401 -> ErrorCode.AUTH_INVALID_TOKEN;
            case 403 -> ErrorCode.AUTH_FORBIDDEN;
            case 404 -> ErrorCode.RESOURCE_NOT_FOUND;
            case 409 -> ErrorCode.RESOURCE_CONFLICT;
            case 429 -> ErrorCode.RATE_LIMITED;
            case 500 -> ErrorCode.INTERNAL_ERROR;
            case 502, 503 -> ErrorCode.FIP_UNREACHABLE;
            // TODO: introduce ErrorCode.FIP_TIMEOUT and use it here once errors-page adds it
            case 504 -> ErrorCode.FIP_UNREACHABLE;
            default -> ErrorCode.INTERNAL_ERROR;
        };
    }
}
