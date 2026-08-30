package com.nxin.chatbot.common.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * echarts 服务端成图服务
 *
 * @author slj
 * @date 2023/12/13 13:15
 **/
@Component
@ConfigurationProperties(prefix = "echartsexport")
@Data
public class EchartsExport {

    private String url;

}
