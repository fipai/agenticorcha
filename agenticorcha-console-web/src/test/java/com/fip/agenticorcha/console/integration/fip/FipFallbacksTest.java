package com.fip.agenticorcha.console.integration.fip;

import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link FipFallbacks}. The policy is the contract between the
 * fip clients and {@code ApiV1ControllerAdvice}:
 *
 * <ul>
 *   <li>4xx → rethrow as-is, advice maps to matching {@link ErrorCode}.</li>
 *   <li>5xx → wrap as {@link ErrorCode#FIP_UNREACHABLE} (signals fip is sick,
 *       which the breaker should track).</li>
 *   <li>IO / unknown → wrap as {@code FIP_UNREACHABLE}.</li>
 * </ul>
 */
class FipFallbacksTest {

    @Test
    void rethrows404AsIs() {
        HttpClientErrorException nf = HttpClientErrorException.create(
                HttpStatus.NOT_FOUND, "Not Found", HttpHeaders.EMPTY,
                "{\"detail\":\"missing\"}".getBytes(StandardCharsets.UTF_8), null);

        assertThatThrownBy(() -> FipFallbacks.translate("getX", nf))
                .isSameAs(nf);
    }

    @Test
    void rethrows409AsIs() {
        HttpClientErrorException conflict = HttpClientErrorException.create(
                HttpStatus.CONFLICT, "Conflict", HttpHeaders.EMPTY,
                "{\"detail\":\"dup\"}".getBytes(StandardCharsets.UTF_8), null);

        assertThatThrownBy(() -> FipFallbacks.translate("createY", conflict))
                .isSameAs(conflict);
    }

    @Test
    void rethrows422AsIs() {
        HttpClientErrorException unprocessable = HttpClientErrorException.create(
                HttpStatus.UNPROCESSABLE_ENTITY, "Unprocessable", HttpHeaders.EMPTY,
                new byte[0], null);

        assertThatThrownBy(() -> FipFallbacks.translate("updateZ", unprocessable))
                .isSameAs(unprocessable);
    }

    @Test
    void wraps500AsFipUnreachable() {
        HttpServerErrorException srv = new HttpServerErrorException(
                HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
                HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8);

        assertThatThrownBy(() -> FipFallbacks.translate("op", srv))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }

    @Test
    void wraps502AsFipUnreachable() {
        HttpServerErrorException badGw = new HttpServerErrorException(
                HttpStatus.BAD_GATEWAY, "Bad Gateway",
                HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8);

        assertThatThrownBy(() -> FipFallbacks.translate("op", badGw))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }

    @Test
    void wrapsIoErrorAsFipUnreachable() {
        ResourceAccessException io = new ResourceAccessException(
                "I/O error on POST", new IOException("connection refused"));

        assertThatThrownBy(() -> FipFallbacks.translate("op", io))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }

    @Test
    void wrapsRuntimeExceptionAsFipUnreachable() {
        assertThatThrownBy(() -> FipFallbacks.translate("op", new RuntimeException("boom")))
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }

    @Test
    void translatedBizExceptionMessageContainsCause() {
        BizException thrown = null;
        try {
            FipFallbacks.translate("op", new RuntimeException("connection refused"));
        } catch (BizException e) {
            thrown = e;
        }
        assertThat(thrown).isNotNull();
        assertThat(thrown.getMessage()).contains("connection refused");
    }
}
