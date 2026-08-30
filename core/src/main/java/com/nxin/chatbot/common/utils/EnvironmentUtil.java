package com.nxin.chatbot.common.utils;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * @Description: 环境
 * @Author: wenyongyuan
 * @Date: 2024/1/11
 **/
@Component
public class EnvironmentUtil {

    public static String thisSystemParam;

    @Autowired
    public void setThisSystemParam(@Value("${spring.profiles.active:dev}") String thisSystemParam) {
        EnvironmentUtil.thisSystemParam = thisSystemParam;
    }
}
