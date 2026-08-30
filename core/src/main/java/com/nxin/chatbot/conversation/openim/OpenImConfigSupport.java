package com.nxin.chatbot.conversation.openim;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;

import java.util.Optional;

/**
 * 从 {@code msgInput} JSON 解析 openIm 配置。
 */
public final class OpenImConfigSupport {

    private OpenImConfigSupport() {
    }

    public static Optional<OpenImConfig> parse(String msgInput) {
        if (StringUtils.isBlank(msgInput)) {
            return Optional.empty();
        }
        try {
            JSONObject root = JSON.parseObject(msgInput);
            if (root == null || !root.containsKey("openIm")) {
                return Optional.empty();
            }
            JSONObject openIm = root.getJSONObject("openIm");
            if (openIm == null) {
                return Optional.empty();
            }
            Integer appId = openIm.getInteger("appId");
            String bizType = openIm.getString("bizType");
            String bizId = openIm.getString("bizId");
            JSONObject targetJson = openIm.getJSONObject("target");
            if (appId == null || StringUtils.isAnyBlank(bizType, bizId) || targetJson == null) {
                return Optional.empty();
            }
            String targetKind = targetJson.getString("kind");
            String targetId = targetJson.getString("id");
            if (StringUtils.isAnyBlank(targetKind, targetId)) {
                return Optional.empty();
            }
            OpenImConfig config = new OpenImConfig();
            config.setAppId(appId);
            config.setBizType(bizType);
            config.setBizId(bizId);
            OpenImConfig.Target target = new OpenImConfig.Target();
            target.setKind(targetKind);
            target.setId(targetId);
            config.setTarget(target);
            return Optional.of(config);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
