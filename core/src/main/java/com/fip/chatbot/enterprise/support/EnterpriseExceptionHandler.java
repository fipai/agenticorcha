package com.nxin.chatbot.enterprise.support;

import com.nxin.common.constants.HttpStatus;
import com.nxin.common.entity.SysResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 企业端包内异常统一响应。
 */
@RestControllerAdvice(basePackages = "com.nxin.chatbot.enterprise")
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
