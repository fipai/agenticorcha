package com.nxin.chatbot.common.handler;

import com.nxin.chatbot.common.exception.AppErrorCode;
import com.nxin.chatbot.common.exception.AppException;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.CommonUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.validation.FieldError;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;

import java.sql.SQLException;
import java.util.List;

/**
 * 异常全局处理
 *  2023/8/12 15:20
 * @author slj
 */
@ControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String TEXT_EVENT_STREAM = "text/event-stream";

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseBody
    public SysResult<?> handleValidationException(MethodArgumentNotValidException ex) {
        List<FieldError> fieldErrors = ex.getBindingResult().getFieldErrors();
        List<String> errorMessages = fieldErrors.stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .toList();

        return SysResult.fail(AppErrorCode.VALIDATION_ERROR.getCode(), "Validation failed:" + errorMessages);
    }

    @ExceptionHandler(AppException.class)
    @ResponseBody
    public SysResult<?> handleAppException(AppException ex) {
        log.warn("捕获到AppException异常：code={}, message={}", ex.getCode(), ex.getMessage(), ex);
        return SysResult.fail(ex.getCode(), ex.getMessage());
    }

    @ResponseBody
    @ExceptionHandler(value = Exception.class)
    public Object javaExceptionHandler(Exception ex, HttpServletRequest request) {
        log.error("捕获到Exception异常：", ex);
        if (ex == null) {
            return SysResult.fail("发生异常");
        }
        // SSE 客户端主动断连属于常见场景，避免再次写出JSON触发二次异常污染日志
        if (isSseDisconnectException(ex, request)) {
            log.info("检测到SSE连接已断开，忽略异常返回: {}", ex.getClass().getSimpleName());
            return null;
        }
        if (ex instanceof DuplicateKeyException) {
            return SysResult.fail(AppErrorCode.DUPLICATE_KEY_ERROR.getCode(), AppErrorCode.DUPLICATE_KEY_ERROR.getDefaultMessage());
        }
        if (ex instanceof SQLException) {
            return SysResult.fail(AppErrorCode.SQL_ERROR.getCode(), AppErrorCode.SQL_ERROR.getDefaultMessage());
        }
        if (ex instanceof BadSqlGrammarException) {
            return SysResult.fail(AppErrorCode.BAD_SQL_GRAMMAR_ERROR.getCode(), AppErrorCode.BAD_SQL_GRAMMAR_ERROR.getDefaultMessage());
        }
        String message = ex.getMessage();
        if (CommonUtils.isContainChinese(message)) {
            return SysResult.fail(AppErrorCode.SYSTEM_ERROR.getCode(), message);
        }
        return SysResult.fail(AppErrorCode.SYSTEM_ERROR.getCode(), AppErrorCode.SYSTEM_ERROR.getDefaultMessage());
    }

    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void asyncRequestNotUsableExceptionHandler(AsyncRequestNotUsableException ex, HttpServletRequest request) {
        if (isSseRequest(request)) {
            log.info("SSE连接断开: {}", ex.getMessage());
            return;
        }
        log.warn("异步请求不可用: {}", ex.getMessage());
    }

    private boolean isSseDisconnectException(Throwable throwable, HttpServletRequest request) {
        if (!isSseRequest(request)) {
            return false;
        }
        Throwable cursor = throwable;
        while (cursor != null) {
            if (cursor instanceof AsyncRequestNotUsableException) {
                return true;
            }
            String message = cursor.getMessage();
            if (message != null) {
                String lowerMessage = message.toLowerCase();
                if (lowerMessage.contains("broken pipe") || lowerMessage.contains("connection reset")
                        || lowerMessage.contains("disconnected client")) {
                    return true;
                }
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private boolean isSseRequest(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String contentType = request.getContentType();
        if (contentType != null && contentType.contains(TEXT_EVENT_STREAM)) {
            return true;
        }
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains(TEXT_EVENT_STREAM);
    }


}
