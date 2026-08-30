package com.nxin.chatbot.schedule.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "chatbot.schedule.dataset-token")
public class ScheduleDatasetTokenProperties {
    private boolean enabled = false;
    private String host = "pdpi.i.nxin.com";
    private String scheme = "http";
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 5000;
    private String menuId = "";
    /** STS 请求头 {@code X-API-Key}，生产经 Apollo 配置，见 sts_api_doc */
    private String apiKey = "";
    private int refreshAheadSeconds = 300;
    private boolean cacheEnabled = true;

    /**
     * Apollo {@code chatbot.schedule.dataset-token.menu-id}，trim 后非空则返回，否则 {@code null}。
     * <p>定时任务 STS 与门户 dataset ApiSet 鉴权（PDPI Cookie 换票）共用。</p>
     */
    public String resolveConfiguredMenuId() {
        if (menuId == null) {
            return null;
        }
        String trimmed = menuId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
