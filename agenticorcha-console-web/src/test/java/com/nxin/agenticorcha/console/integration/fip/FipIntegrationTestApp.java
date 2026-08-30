package com.nxin.agenticorcha.console.integration.fip;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan(
        basePackages = "com.nxin.agenticorcha.console.integration.fip",
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.REGEX,
                pattern = "com\\.nxin\\.agenticorcha\\.console\\.integration\\.fip\\.FipIntegrationTestApp"
        )
)
public class FipIntegrationTestApp {
}
