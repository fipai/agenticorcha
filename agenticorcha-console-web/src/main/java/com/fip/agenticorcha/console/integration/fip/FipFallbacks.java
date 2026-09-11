package com.fip.agenticorcha.console.integration.fip;

import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;

/**
 * Helpers shared by every {@code @CircuitBreaker} fallback in the fip
 * integration package.
 *
 * <p>Resilience4j invokes the fallback for <em>any</em> exception thrown by the
 * protected method, including HTTP 4xx/5xx from fip. {@code ignore-exceptions}
 * only suppresses the breaker statistics, not the fallback. Without this helper
 * every fip-side 409/404/422 would be flattened to a generic 502 FIP_UNREACHABLE
 * before reaching {@code ApiV1ControllerAdvice}.
 *
 * <p>Policy:
 * <ul>
 *   <li><b>4xx</b> from fip → rethrow as-is. The
 *       {@code ApiV1ControllerAdvice} maps the status to the matching
 *       {@link ErrorCode} (409 → RESOURCE_CONFLICT, 404 → RESOURCE_NOT_FOUND,
 *       422 → VALIDATION_ERROR, etc.). These count as business errors on the
 *       fip side, not as breaker failures (see yml
 *       {@code resilience4j.circuitbreaker.instances.fip-*.ignore-exceptions}).
 *   <li><b>5xx</b> from fip → wrap as {@link ErrorCode#FIP_UNREACHABLE}. fip
 *       returning 5xx means the upstream is sick, which is exactly the signal
 *       the breaker should track.
 *   <li><b>IO error / anything else</b> → wrap as {@code FIP_UNREACHABLE}.
 * </ul>
 */
final class FipFallbacks {

    private FipFallbacks() {}

    /**
     * Translate a throwable from a fip client call. Always throws.
     */
    static RuntimeException translate(String op, Throwable t) {
        if (t instanceof HttpClientErrorException) {
            // 4xx — let the controller advice handle it.
            if (t instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException(t);
        }
        if (t instanceof HttpStatusCodeException) {
            // 5xx — wrap as FIP_UNREACHABLE so the breaker still tracks it.
            throw new BizException(ErrorCode.FIP_UNREACHABLE, t.getMessage(), t);
        }
        throw new BizException(ErrorCode.FIP_UNREACHABLE, t.getMessage(), t);
    }
}
