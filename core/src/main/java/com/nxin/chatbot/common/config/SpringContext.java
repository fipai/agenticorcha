package com.nxin.chatbot.common.config;

import cn.dbn.userCenter.client.UserCenterClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
public class SpringContext {
    @Autowired
    private Environment environment;

    @Bean
    public UserCenterClient userCenterClient() {
        return new UserCenterClient(environment.getProperty("uc.url"), environment.getProperty("cas.systemId"), environment.getProperty("cas.cert"));
    }

}
