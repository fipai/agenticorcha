package com.nxin.chatbot.common.properties;

import com.nxin.chatbot.common.utils.MD5;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.text.MessageFormat;

/**
 * 文件上传参数
 *
 * @author slj
 * @date 2022/08/11 09:09
 **/
@Component
@ConfigurationProperties(prefix = "upload")
@Data
public class UploadProperties {

    private String host;
    private String uploadSource;
    private String secretKey;

    public String getSignUrl() {
        Long timestamp = System.currentTimeMillis();
        String sign = MD5.encryption(timestamp + this.secretKey);
        String urlStr = MessageFormat.format("{0}/upload?timestamp={1}&uploadSource={2}&sign={3}", this.host, timestamp.toString(), this.uploadSource, sign);
        return urlStr;
    }
}
