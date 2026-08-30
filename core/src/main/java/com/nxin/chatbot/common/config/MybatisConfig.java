package com.nxin.chatbot.common.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * Mybatis 配置类
 *
 * @author sunlingjun
 * @date 2021-10-07
 */
@Configuration
@MapperScan({"com.nxin.chatbot.*.dao","com.nxin.chatbot.*.*.dao"})
public class MybatisConfig {
}
