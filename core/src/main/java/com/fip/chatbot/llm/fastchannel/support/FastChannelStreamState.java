package com.nxin.chatbot.llm.fastchannel.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import lombok.Getter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 快速通道 SSE 流式片段聚合：正文/推理累积 + 辅助块入库字段 + 待推送结构化事件。
 */
@Getter
public class FastChannelStreamState {

    private final StringBuilder fullContent = new StringBuilder();
    private final StringBuilder fullReasoning = new StringBuilder();
    private final JSONArray citations = new JSONArray();
    private final JSONObject historyExtra = new JSONObject();
    private final List<ChatChannelEvent> pendingAuxEvents = new ArrayList<>();

    public void applyChunk(JSONObject chunk) {
        if (chunk == null || chunk.isEmpty()) {
            return;
        }
        if (chunk.containsKey("conversation_id")) {
            historyExtra.put("brain_conversation_id", chunk.getString("conversation_id"));
        }
        if (chunk.containsKey("injected")) {
            JSONObject injected = chunk.getJSONObject("injected");
            historyExtra.put("injected", injected);
            pendingAuxEvents.add(buildAuxEvent(CallbackType.INJECTED, event -> event.setInjected(injected)));
        }
        if (chunk.containsKey("citation")) {
            Object citation = chunk.get("citation");
            citations.add(citation);
            pendingAuxEvents.add(buildAuxEvent(CallbackType.CITATION, event -> {
                if (citation instanceof JSONObject jsonObject) {
                    event.setCitation(jsonObject);
                } else {
                    event.setCitation(JSONObject.from(citation));
                }
            }));
        }
        if (chunk.containsKey("followups")) {
            JSONArray followups = chunk.getJSONArray("followups");
            historyExtra.put("followups", followups);
            pendingAuxEvents.add(buildAuxEvent(CallbackType.FOLLOWUPS, event -> event.setFollowups(followups)));
        }
        if (chunk.containsKey("trust")) {
            JSONObject trust = chunk.getJSONObject("trust");
            historyExtra.put("trust", trust);
            pendingAuxEvents.add(buildAuxEvent(CallbackType.TRUST, event -> event.setTrust(trust)));
        }
        if (chunk.containsKey("options")) {
            JSONObject options = chunk.getJSONObject("options");
            historyExtra.put("options", options);
            pendingAuxEvents.add(buildAuxEvent(CallbackType.OPTIONS, event -> event.setOptions(options)));
        }
        String delta = chunk.getString("delta");
        if (delta != null && !delta.isEmpty()) {
            fullContent.append(delta);
        }
        String reasoning = chunk.getString("reasoning");
        if (reasoning != null && !reasoning.isEmpty()) {
            fullReasoning.append(reasoning);
        }
    }

    public JSONObject buildHistoryExtra() {
        JSONObject extra = new JSONObject(historyExtra);
        if (!citations.isEmpty()) {
            extra.put("citations", citations);
        }
        if (!fullReasoning.isEmpty()) {
            extra.put("reasoning", fullReasoning.toString());
        }
        return extra;
    }

    public List<ChatChannelEvent> drainPendingAuxEvents() {
        if (pendingAuxEvents.isEmpty()) {
            return Collections.emptyList();
        }
        List<ChatChannelEvent> drained = new ArrayList<>(pendingAuxEvents);
        pendingAuxEvents.clear();
        return drained;
    }

    private static ChatChannelEvent buildAuxEvent(CallbackType callbackType, java.util.function.Consumer<ChatChannelEvent> filler) {
        ChatChannelEvent event = new ChatChannelEvent();
        event.setEvent(callbackType.getCode());
        event.setType(callbackType.getCode());
        filler.accept(event);
        return event;
    }
}
