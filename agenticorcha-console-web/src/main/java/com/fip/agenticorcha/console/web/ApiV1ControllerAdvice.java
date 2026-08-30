package com.nxin.agenticorcha.console.web;

import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.error.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Unified error handling for the {@code /api/v1} surface.
 *
 * <p>Always returns an {@link ErrorResponse} envelope. Stack traces are never
 * leaked to clients; internal errors log full detail but respond with a
 * generic body.
 */
@RestControllerAdvice
@Slf4j
public class ApiV1ControllerAdvice {

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ErrorResponse> handleBiz(BizException e, HttpServletRequest req) {
        ErrorCode code = e.getCode();
        return ResponseEntity.status(code.getHttpStatus()).body(ErrorResponse.of(req, code));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e,
                                                          HttpServletRequest req) {
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(req, ErrorCode.VALIDATION_ERROR,
                        e.getBindingResult().getAllErrors()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraint(ConstraintViolationException e,
                                                          HttpServletRequest req) {
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(req, ErrorCode.VALIDATION_ERROR,
                        e.getConstraintViolations()));
    }

    @ExceptionHandler({AccessDeniedException.class, AuthorizationDeniedException.class})
    public ResponseEntity<ErrorResponse> handleAccessDenied(RuntimeException e,
                                                            HttpServletRequest req) {
        // @PreAuthorize 拒绝 / Spring Security AccessDenied → 403 AUTH_FORBIDDEN（不是 500）
        return ResponseEntity.status(ErrorCode.AUTH_FORBIDDEN.getHttpStatus())
                .body(ErrorResponse.of(req, ErrorCode.AUTH_FORBIDDEN));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotAllowed(HttpRequestMethodNotSupportedException e,
                                                                  HttpServletRequest req) {
        // 没有匹配的方法 → 405 + RESOURCE_NOT_FOUND（无对应语义码，沿用 404 占位）
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ErrorResponse.of(req, ErrorCode.RESOURCE_NOT_FOUND,
                        "method " + e.getMethod() + " not allowed for " + req.getRequestURI()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleAny(Exception e, HttpServletRequest req) {
        log.error("Unhandled exception in /api/v1 surface", e);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.getHttpStatus())
                .body(ErrorResponse.of(req, ErrorCode.INTERNAL_ERROR));
    }
}