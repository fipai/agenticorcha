package com.nxin.agenticorcha.console.common.time;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Clock Bean 提供，便于单测注入 {@code Clock.fixed(...)} 验证时间相关业务。
 * 默认 profile 与 prod/pre/dev 都返回 UTC 系统时钟；test profile 下不注册，
 * 由测试类通过 @MockBean 自行提供固定 Clock。
 */
@Configuration
@Profile("!test")
public class TimeConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
