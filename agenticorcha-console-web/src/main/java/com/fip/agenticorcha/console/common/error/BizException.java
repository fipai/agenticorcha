package com.nxin.agenticorcha.console.common.error;

/**
 * Business exception carrying an {@link ErrorCode} plus optional detail and cause.
 *
 * <p>Surfaces a stable error code to the controller advice so the wire format
 * stays consistent across all controllers.
 */
public class BizException extends RuntimeException {

    private final ErrorCode code;
    private final String detail;

    public BizException(ErrorCode code) {
        super(code.getMessage());
        this.code = code;
        this.detail = null;
    }

    public BizException(ErrorCode code, String detail) {
        super(formatMessage(code, detail));
        this.code = code;
        this.detail = detail;
    }

    /**
     * Convenience overload: code + cause, no separate detail string. Useful at
     * integration boundaries where the only thing we have is a thrown
     * exception (e.g., Resilience4j fallback methods).
     */
    public BizException(ErrorCode code, Throwable cause) {
        super(code.getMessage(), cause);
        this.code = code;
        this.detail = cause != null ? cause.toString() : null;
    }

    public BizException(ErrorCode code, String detail, Throwable cause) {
        super(formatMessage(code, detail), cause);
        this.code = code;
        this.detail = detail;
    }

    private static String formatMessage(ErrorCode code, String detail) {
        return code.getMessage() + (detail != null ? ": " + detail : "");
    }

    public ErrorCode getCode() {
        return code;
    }

    public String getDetail() {
        return detail;
    }
}