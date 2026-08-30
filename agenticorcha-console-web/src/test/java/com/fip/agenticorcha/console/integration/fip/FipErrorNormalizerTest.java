package com.nxin.agenticorcha.console.integration.fip;

import com.nxin.agenticorcha.console.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FipErrorNormalizerTest {

    private final FipErrorNormalizer normalizer = new FipErrorNormalizer();

    @Test
    void maps400ToValidationError() {
        assertThat(normalizer.normalize(400, "bad request")).isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void maps401ToAuthInvalidToken() {
        assertThat(normalizer.normalize(401, "token expired")).isEqualTo(ErrorCode.AUTH_INVALID_TOKEN);
    }

    @Test
    void maps403ToAuthForbidden() {
        assertThat(normalizer.normalize(403, "forbidden")).isEqualTo(ErrorCode.AUTH_FORBIDDEN);
    }

    @Test
    void maps404ToResourceNotFound() {
        assertThat(normalizer.normalize(404, "missing")).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void maps409ToResourceConflict() {
        assertThat(normalizer.normalize(409, "dup")).isEqualTo(ErrorCode.RESOURCE_CONFLICT);
    }

    @Test
    void maps429ToRateLimited() {
        assertThat(normalizer.normalize(429, "throttle")).isEqualTo(ErrorCode.RATE_LIMITED);
    }

    @Test
    void maps500ToInternalError() {
        assertThat(normalizer.normalize(500, "boom")).isEqualTo(ErrorCode.INTERNAL_ERROR);
    }

    @Test
    void maps502ToFipUnreachable() {
        assertThat(normalizer.normalize(502, "bad gateway")).isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }

    @Test
    void maps503ToFipUnreachable() {
        assertThat(normalizer.normalize(503, "unavailable")).isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }

    @Test
    void maps504ToFipUnreachable() {
        // Per Phase 1 plan §3.3, 504 -> FIP_TIMEOUT. Until FIP_TIMEOUT is added to ErrorCode,
        // normalizer maps to FIP_UNREACHABLE.
        assertThat(normalizer.normalize(504, "timeout")).isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }
}
