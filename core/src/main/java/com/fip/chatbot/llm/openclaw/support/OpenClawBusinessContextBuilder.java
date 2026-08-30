package com.nxin.chatbot.llm.openclaw.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.rasa.vo.WebhookVo;

/**
 * OpenClaw / ClawAgent 共用的业务环境参数（与 instructions 中「业务环境参数」、runtime/json payload 同源）。
 */
public final class OpenClawBusinessContextBuilder {

    private OpenClawBusinessContextBuilder() {}

    public static JSONObject build(WebhookVo webhookVo) {
        JSONObject biz = new JSONObject();
        if (webhookVo == null) {
            return biz;
        }
        biz.put("enterpriseId", webhookVo.getEnterpriseId());
        biz.put("groupId", webhookVo.getGroupId());
        biz.put("boId", webhookVo.getBoId());
        biz.put("userId", webhookVo.getBoId());
        String factoryKey = webhookVo.getFactoryKey();
        if (factoryKey != null && webhookVo.getFactoryId() != null) {
            biz.put(factoryKey, webhookVo.getFactoryId());
        }
        if (webhookVo.getMsgInput() != null) {
            try {
                biz.putAll(JSONObject.parseObject(webhookVo.getMsgInput()));
            } catch (RuntimeException ignored) {
                // msgInput 非 JSON 时忽略
            }
        }
        return biz;
    }

    /** ClawAgent {@code POST /v1/agents/runs} 的 {@code env} 字段（仅保留非空标量）。 */
    public static JSONObject toRunEnv(WebhookVo webhookVo) {
        JSONObject source = build(webhookVo);
        JSONObject env = new JSONObject();
        for (String key : source.keySet()) {
            Object value = source.get(key);
            if (value == null) {
                continue;
            }
            if (value instanceof JSONObject || value instanceof com.alibaba.fastjson2.JSONArray) {
                continue;
            }
            String text = String.valueOf(value).trim();
            if (!text.isEmpty()) {
                env.put(key, text);
            }
        }
        return env;
    }
}
