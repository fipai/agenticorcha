package com.nxin.chatbot.knowledge.zsk.model;

import com.alibaba.fastjson2.JSONArray;
import lombok.Builder;
import lombok.Value;

import java.util.Collections;
import java.util.List;

/**
 * 从 msgInput 解析出的开放召回请求参数。
 */
@Value
@Builder
public class ZskRetrieveParams {

    String query;
    @Builder.Default
    List<String> knowledgeBaseIds = Collections.emptyList();
    @Builder.Default
    List<String> knowledgeIds = Collections.emptyList();
    int matchCount;

    public boolean hasRetrieveScope() {
        return !knowledgeBaseIds.isEmpty() || !knowledgeIds.isEmpty();
    }

    public static ZskRetrieveParams empty() {
        return ZskRetrieveParams.builder().query("").matchCount(0).build();
    }

    public JSONArray toKnowledgeBaseIdsJson() {
        JSONArray array = new JSONArray(knowledgeBaseIds.size());
        array.addAll(knowledgeBaseIds);
        return array;
    }

    public JSONArray toKnowledgeIdsJson() {
        JSONArray array = new JSONArray(knowledgeIds.size());
        array.addAll(knowledgeIds);
        return array;
    }
}
