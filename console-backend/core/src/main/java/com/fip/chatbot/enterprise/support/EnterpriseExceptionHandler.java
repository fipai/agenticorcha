package com.fip.chatbot.enterprise.support;

import com.fip.common.constants.HttpStatus;
import com.fip.common.entity.SysResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 企业端包内异常统一响应。
 */
@RestControllerAdvice(basePackages = "com.fip.chatbot.enterprise")
public class EnterpriseExceptionHandler {

    @ExceptionHandler(EnterpriseContextMissingException.class)
    public SysResult<?> handleMissing(EnterpriseContextMissingException ex) {
        return SysResult.fail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(EnterpriseForbiddenException.class)
    public SysResult<?> handleForbidden(EnterpriseForbiddenException ex) {
        return SysResult.fail(HttpStatus.FORBIDDEN, ex.getMessage());
    }
}
