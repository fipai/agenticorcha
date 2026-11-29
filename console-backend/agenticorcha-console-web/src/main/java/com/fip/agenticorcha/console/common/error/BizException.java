package com.fip.agenticorcha.console.common.error;

/**
 * Business exception carrying an {@link ErrorCode} plus optional detail and cause.
 *
 * <p>Surfaces a stable error code to the controller advice so the wire format
 * stays consistent across all controllers.
 */
public class BizException extends RuntimeException {

    private final ErrorCode code;
    private final String detail;
    /**
     * 这条 detail 能不能直接回给终端用户。
     *
     * <p>默认 {@code false}：detail 多半是开发者向的说明，或者是上游异常的原文
     * （见 {@code FipFallbacks} 把 {@code throwable.getMessage()} 当 detail 传进来），
     * 直接回给用户等于泄露内部细节。只有显式用 {@link #userFacing} 构造的才透出。
     */
    private final boolean userFacing;

    public BizException(ErrorCode code) {
        super(code.getMessage());
        this.code = code;
        this.detail = null;
        this.userFacing = false;
    }

    public BizException(ErrorCode code, String detail) {
        super(formatMessage(code, detail));
        this.code = code;
        this.detail = detail;
        this.userFacing = false;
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
        this.userFacing = false;
    }

    public BizException(ErrorCode code, String detail, Throwable cause) {
        super(formatMessage(code, detail), cause);
        this.code = code;
        this.detail = detail;
        this.userFacing = false;
    }

    /**
     * 面向终端用户的业务异常：detail 会原样出现在错误信封的 {@code errorMessage} 里。
     *
     * <p>只在文案确实是写给人看的时候用 —— 比如「审批门禁的任务请到审批中心处理」，
     * 用户得知道下一步做什么，泛泛一句 "Resource conflict" 没有用。
     */
    public static BizException userFacing(ErrorCode code, String message) {
        return new BizException(code, message, null, true);
    }

    private BizException(ErrorCode code, String detail, Throwable cause, boolean userFacing) {
        super(formatMessage(code, detail), cause);
        this.code = code;
        this.detail = detail;
        this.userFacing = userFacing;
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

    public boolean isUserFacing() {
        return userFacing;
    }
}
