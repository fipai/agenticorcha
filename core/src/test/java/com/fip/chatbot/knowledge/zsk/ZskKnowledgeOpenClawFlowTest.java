package com.nxin.chatbot.knowledge.zsk;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveChunk;
import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveParams;
import com.nxin.chatbot.knowledge.zsk.support.ZskKnowledgeChunkDeduplicator;
import com.nxin.chatbot.knowledge.zsk.support.ZskKnowledgeContextFormatter;
import com.nxin.chatbot.knowledge.zsk.support.ZskKnowledgeTestFixtures;
import com.nxin.chatbot.knowledge.zsk.support.ZskMsgInputSupport;
import com.nxin.chatbot.llm.openclaw.support.OpenClawBusinessContextBuilder;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OpenClaw 知识库整体流程（单元）：绑定合并 → 参数解析 → 去冗余 → 格式化 → instructions 拼装。
 */
class ZskKnowledgeOpenClawFlowTest {

    static final String TEST_KB_ID = ZskKnowledgeTestFixtures.TEST_KB_ID;

    @Test
    void fullFlow_mergeDedupeFormatAndBuildInstructions() {
        KnowledgeBase kb = new KnowledgeBase();
        kb.setBaseType(3);
        kb.setBusinessId(TEST_KB_ID);

        JSONObject msgInput = ZskMsgInputSupport.mergeBoundZskKnowledgeBaseIds(List.of(kb), new JSONObject());
        msgInput.put("match_count", 5);

        ZskRetrieveParams params = ZskMsgInputSupport.parseRetrieveParams("退款规则是什么", msgInput, 10);
        assertTrue(params.hasRetrieveScope());
        assertTrue(params.getKnowledgeBaseIds().contains(TEST_KB_ID));

        List<ZskRetrieveChunk> raw = List.of(
                ZskRetrieveChunk.of(TEST_KB_ID, "doc-1", "退款规则：购买后7日内可无理由退款。", 0.92, "embedding"),
                ZskRetrieveChunk.of(TEST_KB_ID, "doc-1", "退款规则：购买后7日内可无理由退款。", 0.80, "embedding"),
                ZskRetrieveChunk.of(TEST_KB_ID, "doc-2", "购买后7日内可无理由退款", 0.85, "embedding")
        );
        List<ZskRetrieveChunk> dedup = ZskKnowledgeChunkDeduplicator.deduplicate(raw);
        assertEquals(1, dedup.size(), "重复与子串冗余应被去除");

        String injectContext = ZskKnowledgeContextFormatter.format(dedup, 8000);
        assertTrue(injectContext.contains(ZskKnowledgeContextFormatter.SECTION_HEADER));
        assertTrue(injectContext.contains("[片段-1 | 相关度 0.92]"));
        assertTrue(injectContext.contains("退款规则"));
        assertFalse(injectContext.contains(TEST_KB_ID), "不应暴露知识库 UUID");

        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setMsgInput(msgInput.toJSONString());
        webhookVo.setBoId("1787161");
        Messages messages = new Messages();
        messages.setTitle("退款规则是什么");
        webhookVo.setMessages(messages);

        JSONObject biz = OpenClawBusinessContextBuilder.build(webhookVo);
        ZskMsgInputSupport.stripRetrieveControlFields(biz);
        assertFalse(biz.containsKey("knowledge_base_ids"));
        assertFalse(biz.containsKey("match_count"));

        String instructions = injectContext + "\n\n【业务环境参数：" + biz.toJSONString() + "】";
        assertTrue(instructions.indexOf(ZskKnowledgeContextFormatter.SECTION_HEADER)
                < instructions.indexOf("【业务环境参数"));
    }
}
