package com.nxin.chatbot.knowledge.zsk.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveParams;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZskMsgInputSupportTest {

    @Test
    void mergeBoundZskKnowledgeBaseIds_whenMsgInputNull_createsIdsFromBindings() {
        KnowledgeBase kb = new KnowledgeBase();
        kb.setBaseType(3);
        kb.setBusinessId("5ced7f22-1408-4ea7-8a8b-add446cc52df");

        JSONObject merged = ZskMsgInputSupport.mergeBoundZskKnowledgeBaseIds(List.of(kb), null);

        assertEquals(1, merged.getJSONArray("knowledge_base_ids").size());
        assertEquals("5ced7f22-1408-4ea7-8a8b-add446cc52df", merged.getJSONArray("knowledge_base_ids").getString(0));
    }

    @Test
    void mergeBoundZskKnowledgeBaseIds_unionsExistingAndBound() {
        KnowledgeBase kb = new KnowledgeBase();
        kb.setBaseType(3);
        kb.setBusinessId("bound-id");

        JSONObject msgInput = new JSONObject();
        msgInput.put("knowledge_base_ids", JSONArray.of("existing-id"));

        JSONObject merged = ZskMsgInputSupport.mergeBoundZskKnowledgeBaseIds(List.of(kb), msgInput);

        JSONArray ids = merged.getJSONArray("knowledge_base_ids");
        assertEquals(2, ids.size());
        assertEquals("existing-id", ids.getString(0));
        assertEquals("bound-id", ids.getString(1));
    }

    @Test
    void buildZskKnowledgePayload_readsMergedMsgInput() {
        JSONObject msgInput = new JSONObject();
        msgInput.put("knowledge_base_ids", JSONArray.of("kb-1"));
        msgInput.put("knowledge_ids", JSONArray.of("doc-1"));

        JSONObject payload = ZskMsgInputSupport.buildZskKnowledgePayload(msgInput);

        assertFalse(payload.isEmpty());
        assertEquals(1, payload.getJSONArray("knowledge_base_ids").size());
        assertEquals(1, payload.getJSONArray("knowledge_ids").size());
    }

    @Test
    void parseRetrieveParams_readsMatchCount() {
        JSONObject msgInput = new JSONObject();
        msgInput.put("knowledge_base_ids", JSONArray.of("kb-1"));
        msgInput.put("match_count", 7);

        ZskRetrieveParams params = ZskMsgInputSupport.parseRetrieveParams("退款规则", msgInput, 10);

        assertTrue(params.hasRetrieveScope());
        assertEquals("退款规则", params.getQuery());
        assertEquals(7, params.getMatchCount());
    }

    @Test
    void stripRetrieveControlFields_removesKbIds() {
        JSONObject biz = new JSONObject();
        biz.put("enterpriseId", "1");
        biz.put("knowledge_base_ids", JSONArray.of("kb-1"));
        biz.put("match_count", 5);

        ZskMsgInputSupport.stripRetrieveControlFields(biz);

        assertEquals("1", biz.getString("enterpriseId"));
        assertFalse(biz.containsKey("knowledge_base_ids"));
        assertFalse(biz.containsKey("match_count"));
    }
}
