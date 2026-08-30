package com.nxin.chatbot.common.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Rasa 服务
 *
 * @author slj
 * @date 2023/06/08 14:57
 **/
@Component
@ConfigurationProperties(prefix = "rasa")
@Data
public class RasaProperties {
    private String host;
    private String webhookUrl;
}
