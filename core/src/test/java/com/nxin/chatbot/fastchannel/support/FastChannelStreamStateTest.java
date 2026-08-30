package com.nxin.chatbot.fastchannel.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelStreamState;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FastChannelStreamStateTest {

    @Test
    void applyChunk_collectsInjectedMultipleCitationsAndFollowups() {
        FastChannelStreamState state = new FastChannelStreamState();

        state.applyChunk(JSONObject.parseObject("""
                {"conversation_id":"brain-conv-1"}
                """));
        state.applyChunk(JSONObject.parseObject("""
                {"injected":{"skills":[{"id":"cs1","name":"猪场存栏技能","reason":"触发词:猪场存栏"}],"kb":[]}}
                """));
        state.applyChunk(JSONObject.parseObject("""
                {"citation":{"aggregates":[1,2,3]}}
                """));
        state.applyChunk(JSONObject.parseObject("""
                {"citation":{"id":2,"kind":"skill","reason":"触发词:猪场存栏"}}
                """));
        state.applyChunk(JSONObject.parseObject("""
                {"followups":["看看分场/分车间明细?","和上月做个环比?"]}
                """));
        state.applyChunk(JSONObject.parseObject("""
                {"delta":"截至"}
                """));
        state.applyChunk(JSONObject.parseObject("""
                {"followups":["哪个维度偏低、原因是什么?"]}
                """));
        state.applyChunk(JSONObject.parseObject("""
                {"trust":{"level":"high","basis":"充分"}}
                """));

        assertEquals("截至", state.getFullContent().toString());
        JSONObject extra = state.buildHistoryExtra();
        assertEquals("brain-conv-1", extra.getString("brain_conversation_id"));
        assertNotNull(extra.getJSONObject("injected"));
        assertEquals(2, extra.getJSONArray("citations").size());
        assertEquals(1, extra.getJSONArray("followups").size());
        assertEquals("哪个维度偏低、原因是什么?", extra.getJSONArray("followups").getString(0));
        assertEquals("high", extra.getJSONObject("trust").getString("level"));

        var auxEvents = state.drainPendingAuxEvents();
        assertEquals(6, auxEvents.size());
        assertAuxEvent(auxEvents.get(0), CallbackType.INJECTED, "injected");
        assertAuxEvent(auxEvents.get(1), CallbackType.CITATION, "citation");
        assertAuxEvent(auxEvents.get(2), CallbackType.CITATION, "citation");
        assertAuxEvent(auxEvents.get(3), CallbackType.FOLLOWUPS, "followups");
        assertAuxEvent(auxEvents.get(4), CallbackType.FOLLOWUPS, "followups");
        assertAuxEvent(auxEvents.get(5), CallbackType.TRUST, "trust");
        assertNotNull(auxEvents.get(1).getCitation().getJSONArray("aggregates"));
        assertTrue(auxEvents.get(4).getFollowups().contains("哪个维度偏低、原因是什么?"));
    }

    private static void assertAuxEvent(ChatChannelEvent event, CallbackType callbackType, String payloadField) {
        assertEquals(callbackType.getCode(), event.getEvent());
        assertEquals(callbackType.getCode(), event.getType());
        switch (payloadField) {
            case "injected" -> assertNotNull(event.getInjected());
            case "citation" -> assertNotNull(event.getCitation());
            case "followups" -> assertNotNull(event.getFollowups());
            case "trust" -> assertNotNull(event.getTrust());
            default -> throw new IllegalArgumentException("unknown payload field: " + payloadField);
        }
    }
}
