package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.knowledge.zsk.client.ZskKnowledgeApiClient;
import lombok.extern.slf4j.Slf4j;

/**
 * @deprecated 请注入 {@link ZskKnowledgeApiClient}，本类仅为兼容保留。
 */
@Deprecated
@Slf4j
public class ZskKnowledgeUtils {

    private static final ZskKnowledgeApiClient DELEGATE = new ZskKnowledgeApiClient();

    private ZskKnowledgeUtils() {
    }

    public static JSONObject listUserKnowledgeBases(String cookie, boolean includeShared) {
        return DELEGATE.listUserKnowledgeBases(cookie, includeShared);
    }
}
