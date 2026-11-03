package com.fip.agenticorcha.console.web;

import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.error.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.MethodParameter;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ApiV1ControllerAdvice}. Avoids {@code @WebMvcTest} so
 * the rest of the application context (which is still being assembled by
 * sibling subagents) does not have to be wired up.
 */
class ApiV1ControllerAdviceTest {

    private ApiV1ControllerAdvice advice;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        advice = new ApiV1ControllerAdvice();
        request = new MockHttpServletRequest("GET", "/api/v1/dummy/not-found");
        MDC.clear();
    }

    @Test
    void bizExceptionIsTranslatedToErrorEnvelope() {
        BizException ex = new BizException(ErrorCode.RESOURCE_NOT_FOUND);
        ResponseEntity<ErrorResponse> resp = advice.handleBiz(ex, request);
        assertThat(resp.getStatusCode().value()).isEqualTo(404);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().errorCode()).isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(resp.getBody().errorMessage()).isEqualTo("Resource not found");
        assertThat(resp.getBody().timestamp()).isNotNull();
        assertThat(resp.getBody().requestId()).isNull();
        assertThat(resp.getBody().details()).isNull();
    }

    @Test
    void bizExceptionCarriesMdcRequestIdIntoBody() {
        MDC.put("requestId", "rid-xyz");
        try {
            ResponseEntity<ErrorResponse> resp = advice.handleBiz(
                    new BizException(ErrorCode.AUTH_FORBIDDEN), request);
            assertThat(resp.getBody().requestId()).isEqualTo("rid-xyz");
        } finally {
            MDC.clear();
        }
    }

    @Test
    void forbiddenBizExceptionReturns403() {
        ResponseEntity<ErrorResponse> resp = advice.handleBiz(
                new BizException(ErrorCode.AUTH_FORBIDDEN), request);
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        assertThat(resp.getBody().errorCode()).isEqualTo("AUTH_FORBIDDEN");
    }

    @Test
    void validationFailureReturns400WithErrorList() {
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "req");
        binding.addError(new FieldError("req", "name", "must not be blank"));
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(
                mock(MethodParameter.class), binding);

        ResponseEntity<ErrorResponse> resp = advice.handleValidation(ex, request);

        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(resp.getBody().errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(resp.getBody().details()).isNotNull();
        assertThat(resp.getBody().details().toString()).contains("must not be blank");
    }

    @Test
    void constraintViolationExceptionReturns400WithViolationSet() {
        @SuppressWarnings("unchecked")
        ConstraintViolation<Object> v = mock(ConstraintViolation.class);
        Path path = mock(Path.class);
        when(path.toString()).thenReturn("page");
        when(v.getPropertyPath()).thenReturn(path);
        when(v.getMessage()).thenReturn("must be >= 1");
        ConstraintViolationException ex = new ConstraintViolationException(Set.of(v));

        ResponseEntity<ErrorResponse> resp = advice.handleConstraint(ex, request);

        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(resp.getBody().errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(resp.getBody().details()).isNotNull();
    }

    @Test
    void missingRequestParameterReturns400Not500() {
        MissingServletRequestParameterException ex = new MissingServletRequestParameterException(
                "q", "String");

        ResponseEntity<ErrorResponse> resp = advice.handleBadRequest(ex, request);

        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(resp.getBody().errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(resp.getBody().errorMessage()).contains("q");
    }

    @Test
    void unhandledExceptionReturns500InternalError() {        RuntimeException ex = new RuntimeException("secret stack trace");
        ResponseEntity<ErrorResponse> resp = advice.handleAny(ex, request);
        assertThat(resp.getStatusCode().value()).isEqualTo(500);
        assertThat(resp.getBody().errorCode()).isEqualTo("INTERNAL_ERROR");
        assertThat(resp.getBody().errorMessage()).isEqualTo("Internal server error");
        // stack trace must not leak
        assertThat(resp.getBody().errorMessage()).doesNotContain("secret");
    }

    @Test
    void allResponsesHaveFiveFields() {
        ResponseEntity<ErrorResponse> resp = advice.handleBiz(
                new BizException(ErrorCode.RATE_LIMITED), request);
        ErrorResponse body = resp.getBody();
        assertThat(body).isNotNull();
        // errorCode, errorMessage, timestamp are always populated
        assertThat(body.errorCode()).isNotBlank();
        assertThat(body.errorMessage()).isNotBlank();
        assertThat(body.timestamp()).isNotNull();
    }

    @Test
    void bizExceptionWithDetailPreservesCode() {
        BizException ex = new BizException(ErrorCode.VALIDATION_ERROR, "page must be >= 1");
        ResponseEntity<ErrorResponse> resp = advice.handleBiz(ex, request);
        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(resp.getBody().errorCode()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void handlesNullRequestGracefully() {
        // HttpServletRequest is never actually null in MVC, but the advice
        // signature accepts it; the response factory must not NPE.
        ResponseEntity<ErrorResponse> resp = advice.handleBiz(
                new BizException(ErrorCode.INTERNAL_ERROR),
                (HttpServletRequest) null);
        assertThat(resp.getStatusCode().value()).isEqualTo(500);
    }

    @Test
    void fipUnreachableBizExceptionReturns502() {
        ResponseEntity<ErrorResponse> resp = advice.handleBiz(
                new BizException(ErrorCode.FIP_UNREACHABLE), request);
        assertThat(resp.getStatusCode().value()).isEqualTo(502);
        assertThat(resp.getBody().errorCode()).isEqualTo("FIP_UNREACHABLE");
        assertThat(resp.getBody().errorMessage()).isEqualTo("fip_platform unreachable");
    }
}