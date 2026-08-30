package com.nxin.agenticorcha.console.common.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.io.IOException;
import java.time.Instant;

/**
 * Phase 1 unified error envelope (EPIC-4). Always 5 fields:
 * requestId, errorCode, errorMessage, details, timestamp.
 */
public record ErrorResponse(
        String requestId,
        String errorCode,
        String errorMessage,
        Object details,
        Instant timestamp
) {

    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();

    public static ErrorResponse of(HttpServletRequest req, ErrorCode code) {
        return new ErrorResponse(
                MDC.get("requestId"),
                code.getCode(),
                code.getMessage(),
                null,
                Instant.now()
        );
    }

    public static ErrorResponse of(HttpServletRequest req, ErrorCode code, Object details) {
        return new ErrorResponse(
                MDC.get("requestId"),
                code.getCode(),
                code.getMessage(),
                details,
                Instant.now()
        );
    }

    public static ErrorResponse of(HttpServletRequest req, ErrorCode code, String customMessage) {
        return new ErrorResponse(
                MDC.get("requestId"),
                code.getCode(),
                customMessage != null ? customMessage : code.getMessage(),
                null,
                Instant.now()
        );
    }

    public void writeTo(HttpServletResponse res) throws IOException {
        res.setStatus(mapStatus());
        res.setContentType("application/json;charset=utf-8");
        MAPPER.writeValue(res.getWriter(), this);
    }

    private int mapStatus() {
        for (ErrorCode ec : ErrorCode.values()) {
            if (ec.getCode().equals(this.errorCode)) {
                return ec.getHttpStatus();
            }
        }
        return 500;
    }
}