package com.nxin.agenticorcha.console.common.error;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BizExceptionTest {

    @Test
    void singleArgConstructorSetsCode() {
        BizException ex = new BizException(ErrorCode.RESOURCE_NOT_FOUND);
        assertThat(ex.getCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
        assertThat(ex.getDetail()).isNull();
        assertThat(ex.getMessage()).isEqualTo("Resource not found");
        assertThat(ex.getCause()).isNull();
    }

    @Test
    void twoArgConstructorIncludesDetailInMessage() {
        BizException ex = new BizException(ErrorCode.VALIDATION_ERROR, "page must be >= 1");
        assertThat(ex.getCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(ex.getDetail()).isEqualTo("page must be >= 1");
        assertThat(ex.getMessage()).contains("page must be >= 1");
    }

    @Test
    void threeArgConstructorIncludesCause() {
        Throwable cause = new IllegalStateException("boom");
        BizException ex = new BizException(ErrorCode.FIP_UNREACHABLE, "downstream", cause);
        assertThat(ex.getCode()).isEqualTo(ErrorCode.FIP_UNREACHABLE);
        assertThat(ex.getDetail()).isEqualTo("downstream");
        assertThat(ex.getCause()).isSameAs(cause);
        assertThat(ex.getMessage()).contains("downstream");
    }

    @Test
    void messageWithNullDetailFallsBackToCodeMessage() {
        BizException ex = new BizException(ErrorCode.AUTH_FORBIDDEN, (String) null);
        assertThat(ex.getMessage()).isEqualTo("Access denied");
    }

    @Test
    void messageWithEmptyDetailIncludesColonSeparator() {
        BizException ex = new BizException(ErrorCode.AUTH_FORBIDDEN, "");
        // Empty string is non-null so it's appended (with ": " separator).
        assertThat(ex.getMessage()).isEqualTo("Access denied: ");
    }

    @Test
    void extendsRuntimeException() {
        assertThat(RuntimeException.class).isAssignableFrom(BizException.class);
    }
}