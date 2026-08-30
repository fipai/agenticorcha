package com.nxin.chatbot.digital.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.knowledge.zsk.support.ZskMsgInputSupport;

import java.util.List;

/**
 * @deprecated 请使用 {@link ZskMsgInputSupport}，本类仅为兼容保留。
 */
@Deprecated
public final class ZskKnowledgeMsgInputSupport {

    public static final int BASE_TYPE_ZSK = com.nxin.chatbot.knowledge.zsk.ZskKnowledgeConstants.BASE_TYPE_ZSK;

    private ZskKnowledgeMsgInputSupport() {
    }

    public static JSONObject mergeBoundZskKnowledgeBaseIds(List<KnowledgeBase> boundList, JSONObject msgInput) {
        return ZskMsgInputSupport.mergeBoundZskKnowledgeBaseIds(boundList, msgInput);
    }

    public static JSONObject buildZskKnowledgePayload(JSONObject msgInput) {
        return ZskMsgInputSupport.buildZskKnowledgePayload(msgInput);
    }

    public static List<String> extractZskBusinessIds(List<KnowledgeBase> boundList) {
        return ZskMsgInputSupport.extractZskBusinessIds(boundList);
    }
}
