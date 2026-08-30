package com.nxin.chatbot.common.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * im-manage 服务配置。
 * <p>
 * 域名 {@code host} 由 Apollo {@code im-manage.host} 注入。
 */
@Component
@ConfigurationProperties(prefix = "im-manage")
@Data
public class ImManageProperties {

    /**
     * im-manage 服务域名（Apollo：im-manage.host）
     */
    private String host;
}
