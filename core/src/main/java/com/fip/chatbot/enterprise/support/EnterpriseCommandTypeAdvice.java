package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.digital.dao.CommandGroupDao;
import com.nxin.chatbot.digital.domain.Command;
import com.nxin.chatbot.digital.domain.CommandGroup;
import com.nxin.chatbot.digital.enums.DigitalCommandTypeEnum;
import com.nxin.chatbot.enterprise.controller.EnterpriseCommandController;
import jakarta.annotation.Resource;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.Type;

/**
 * 企业端新增/更新指令时，若未传 commandType，在 Bean Validation 之前按分类补全。
 */
@ControllerAdvice(assignableTypes = EnterpriseCommandController.class)
public class EnterpriseCommandTypeAdvice extends RequestBodyAdviceAdapter {

    @Resource
    private CommandGroupDao commandGroupDao;

    @Override
    public boolean supports(MethodParameter methodParameter, Type targetType,
        Class<? extends HttpMessageConverter<?>> converterType) {
        Class<?> paramType = methodParameter.getParameterType();
        return paramType != null && Command.class.isAssignableFrom(paramType);
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
        Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        if (!(body instanceof Command command) || command.getCommandType() != null || command.getGroupId() == null) {
            return body;
        }
        CommandGroup group = commandGroupDao.selectByPrimaryKey(command.getGroupId());
        command.setCommandType(DigitalCommandTypeEnum.orCommon(group != null ? group.getCommandType() : null));
        return body;
    }
}
