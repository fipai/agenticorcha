package com.fip.agenticorcha.console.web;

import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.error.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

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
        // 只有显式标记为面向用户的异常才把 detail 透出去；其余一律用错误码的
        // 默认文案 —— detail 里可能有上游异常原文，透出去就是泄露。
        String message = e.isUserFacing() ? e.getDetail() : null;
        return ResponseEntity.status(code.getHttpStatus()).body(ErrorResponse.of(req, code, message));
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

    /**
     * Spring 自己的绑定/转换异常之前没有 handler，全部落到兜底的
     * {@code Exception} → 500 INTERNAL_ERROR：客户端少传一个 query 参数
     * （如 {@code GET /api/v1/search} 少了 {@code q}）被报成"服务端故障"，
     * 调用方分不清是自己传错还是服务坏了。这些都是 400。
     */
    @ExceptionHandler({
            ServletRequestBindingException.class,
            HttpMessageNotReadableException.class,
            TypeMismatchException.class,
            BindException.class,
            HandlerMethodValidationException.class
    })
    public ResponseEntity<ErrorResponse> handleBadRequest(Exception e, HttpServletRequest req) {
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(req, ErrorCode.VALIDATION_ERROR, e.getMessage()));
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

    /**
     * Spring 6 static-resource handler raises this for paths the dispatcher
     * can't resolve. Map to 404 RESOURCE_NOT_FOUND instead of letting it
     * fall through to the generic 500 handler.
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException e,
                                                           HttpServletRequest req) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ErrorResponse.of(req, ErrorCode.RESOURCE_NOT_FOUND,
                        "no resource at " + req.getRequestURI()));
    }

    /**
     * 4xx surfaced from fip's write endpoints (after Resilience4j
     * {@code ignore-exceptions} keeps them out of the breaker fallback).
     * Maps to the matching {@link ErrorCode} so the wire contract stays
     * consistent with read-side errors.
     */
    @ExceptionHandler({HttpClientErrorException.class, HttpStatusCodeException.class})
    public ResponseEntity<ErrorResponse> handleFipClientError(HttpStatusCodeException e,
                                                              HttpServletRequest req) {
        ErrorCode code;
        if (e instanceof HttpClientErrorException.NotFound) {
            code = ErrorCode.RESOURCE_NOT_FOUND;
        } else if (e instanceof HttpClientErrorException.Conflict) {
            code = ErrorCode.RESOURCE_CONFLICT;
        } else if (e instanceof HttpClientErrorException.Unauthorized
                || e instanceof HttpClientErrorException.Forbidden) {
            code = ErrorCode.AUTH_FORBIDDEN;
        } else if (e instanceof HttpClientErrorException.BadRequest) {
            code = ErrorCode.VALIDATION_ERROR;
        } else {
            code = ErrorCode.INTERNAL_ERROR;
        }
        log.warn("fip write returned {}: {}", e.getStatusCode(), e.getStatusText());
        return ResponseEntity.status(code.getHttpStatus())
                .body(ErrorResponse.of(req, code, e.getStatusText()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleAny(Exception e, HttpServletRequest req) {
        log.error("Unhandled exception in /api/v1 surface", e);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.getHttpStatus())
                .body(ErrorResponse.of(req, ErrorCode.INTERNAL_ERROR));
    }
}