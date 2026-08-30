package com.fip.chatbot.common.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * Mybatis 配置类
 *
 * @author sunlingjun
 * @date 2021-10-07
 */
@Configuration
@MapperScan({"com.fip.chatbot.*.dao","com.fip.chatbot.*.*.dao"})
public class MybatisConfig {
}
