package com.nxin.chatbot.common.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * @author sunlingjun
 * @date 2022-06-21
 * @description log通用方法
 */
public class LogUtils {

    private static final Logger LOGGER = LoggerFactory.getLogger(LogUtils.class);
    private static final String SERVICEMESSAGE = "[业务信息]";
    private static final String SERVICEEXCEPTION = "[业务异常]";
    private static final String SYSTEMEXCEPTION = "[系统异常]";

    //需要打印的说明性日志
    public static void SERVICE_INFO(String content) {
        LOGGER.info(SERVICEMESSAGE + content);
    }

    //不符合业务规则校验
    public static void SERVICE_EXCEPTION(String content) {
        LOGGER.error(SERVICEEXCEPTION + content);
    }

    //未捕获的、未定义的异常
    public static void SYSTEM_EXCEPTION(String content) {
        LOGGER.error(SYSTEMEXCEPTION + content);
    }
}
