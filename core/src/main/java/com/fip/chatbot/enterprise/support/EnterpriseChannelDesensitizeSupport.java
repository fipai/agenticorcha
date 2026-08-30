package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.common.utils.DesensitizedUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;

/**
 * 企业端通道详情脱敏：剥离/打码密钥字段，避免 info 泄漏平台密钥。
 */
public final class EnterpriseChannelDesensitizeSupport {

    private EnterpriseChannelDesensitizeSupport() {
    }

    /**
     * 返回可对企业展示的副本；不修改入参（缓存对象安全）。
     */
    public static BotChannel forEnterpriseView(BotChannel source) {
        if (source == null) {
            return null;
        }
        BotChannel copy = new BotChannel();
        BeanUtils.copyProperties(source, copy);
        copy.setAppKey(maskSecret(copy.getAppKey()));
        copy.setAuthValue(maskSecret(copy.getAuthValue()));
        return copy;
    }

    static String maskSecret(String value) {
        if (StringUtils.isBlank(value)) {
            return value;
        }
        if (value.length() <= 8) {
            return "********";
        }
        return DesensitizedUtils.desensitizedStr(value, 4, 4);
    }
}
