package com.nxin.chatbot.knowledge.zsk.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.knowledge.zsk.ZskKnowledgeConstants;
import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveParams;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * ZSK msgInput 解析、数字人绑定库合并、业务上下文字段过滤。
 */
public final class ZskMsgInputSupport {

    private ZskMsgInputSupport() {
    }

    /**
     * 将数字人绑定的 ZSK 库 {@code business_id} 并入 {@code knowledge_base_ids}（并集去重）。
     */
    public static JSONObject mergeBoundZskKnowledgeBaseIds(List<KnowledgeBase> boundList, JSONObject msgInput) {
        List<String> zskIds = extractZskBusinessIds(boundList);
        if (zskIds.isEmpty()) {
            return msgInput;
        }
        JSONObject target = msgInput != null ? msgInput : new JSONObject();
        JSONArray merged = mergeKnowledgeBaseIds(target.getJSONArray(ZskKnowledgeConstants.FIELD_KNOWLEDGE_BASE_IDS), zskIds);
        target.put(ZskKnowledgeConstants.FIELD_KNOWLEDGE_BASE_IDS, merged);
        return target;
    }

    /**
     * 从合并后的 msgInput 提取供下游模型使用的 {@code zsk_knowledge} 载荷（Zxh2 等通道）。
     */
    public static JSONObject buildZskKnowledgePayload(JSONObject msgInput) {
        JSONObject zskKnowledge = new JSONObject(2);
        if (msgInput == null) {
            return zskKnowledge;
        }
        JSONArray kbIds = msgInput.getJSONArray(ZskKnowledgeConstants.FIELD_KNOWLEDGE_BASE_IDS);
        if (kbIds != null && !kbIds.isEmpty()) {
            zskKnowledge.put(ZskKnowledgeConstants.FIELD_KNOWLEDGE_BASE_IDS, kbIds);
        }
        JSONArray knowledgeIds = msgInput.getJSONArray(ZskKnowledgeConstants.FIELD_KNOWLEDGE_IDS);
        if (knowledgeIds != null && !knowledgeIds.isEmpty()) {
            zskKnowledge.put(ZskKnowledgeConstants.FIELD_KNOWLEDGE_IDS, knowledgeIds);
        }
        return zskKnowledge;
    }

    public static List<String> extractZskBusinessIds(List<KnowledgeBase> boundList) {
        if (boundList == null || boundList.isEmpty()) {
            return List.of();
        }
        List<String> ids = new ArrayList<>();
        for (KnowledgeBase knowledgeBase : boundList) {
            if (knowledgeBase == null || !Objects.equals(knowledgeBase.getBaseType(), ZskKnowledgeConstants.BASE_TYPE_ZSK)) {
                continue;
            }
            String businessId = StringUtils.trimToNull(knowledgeBase.getBusinessId());
            if (businessId == null) {
                businessId = StringUtils.trimToNull(knowledgeBase.getKnowledgeName());
            }
            if (businessId != null) {
                ids.add(businessId);
            }
        }
        return ids;
    }

    /**
     * 解析 msgInput JSON 字符串；非法 JSON 返回空对象。
     */
    public static JSONObject parseMsgInput(String msgInput) {
        if (StringUtils.isBlank(msgInput)) {
            return new JSONObject();
        }
        try {
            JSONObject parsed = JSONObject.parseObject(msgInput);
            return parsed != null ? parsed : new JSONObject();
        } catch (RuntimeException ignored) {
            return new JSONObject();
        }
    }

    /**
     * 从 msgInput 与 userQuery 构造开放召回参数。
     */
    public static ZskRetrieveParams parseRetrieveParams(String userQuery, JSONObject msgInput, int defaultMatchCount) {
        if (msgInput == null) {
            msgInput = new JSONObject();
        }
        List<String> kbIds = readStringArray(msgInput.getJSONArray(ZskKnowledgeConstants.FIELD_KNOWLEDGE_BASE_IDS));
        List<String> knowledgeIds = readStringArray(msgInput.getJSONArray(ZskKnowledgeConstants.FIELD_KNOWLEDGE_IDS));
        int matchCount = defaultMatchCount;
        if (msgInput.containsKey(ZskKnowledgeConstants.FIELD_MATCH_COUNT)) {
            Integer configured = msgInput.getInteger(ZskKnowledgeConstants.FIELD_MATCH_COUNT);
            if (configured != null && configured > 0) {
                matchCount = configured;
            }
        }
        return ZskRetrieveParams.builder()
                .query(StringUtils.defaultString(userQuery).trim())
                .knowledgeBaseIds(kbIds)
                .knowledgeIds(knowledgeIds)
                .matchCount(matchCount)
                .build();
    }

    /**
     * 从业务上下文中移除仅用于召回控制的字段，避免进入对用户可见的 instructions。
     */
    public static void stripRetrieveControlFields(JSONObject businessContext) {
        if (businessContext == null) {
            return;
        }
        ZskKnowledgeConstants.RETRIEVE_CONTROL_FIELDS.forEach(businessContext::remove);
    }

    static JSONArray mergeKnowledgeBaseIds(JSONArray existing, List<String> boundIds) {
        Set<String> ordered = new LinkedHashSet<>();
        if (existing != null) {
            for (int i = 0; i < existing.size(); i++) {
                String id = StringUtils.trimToNull(existing.getString(i));
                if (id != null) {
                    ordered.add(id);
                }
            }
        }
        ordered.addAll(boundIds);
        JSONArray merged = new JSONArray(ordered.size());
        merged.addAll(ordered);
        return merged;
    }

    static List<String> readStringArray(JSONArray array) {
        if (array == null || array.isEmpty()) {
            return List.of();
        }
        List<String> ids = new ArrayList<>(array.size());
        for (int i = 0; i < array.size(); i++) {
            String id = StringUtils.trimToNull(array.getString(i));
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }
}
