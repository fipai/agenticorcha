package com.nxin.chatbot.engram.domain;

import com.alibaba.fastjson2.JSONObject;
import lombok.Value;

/**
 * AI Brain external recall 适配为 Redis / agent_data 的 soul + memory 快照。
 */
@Value
public class AiBrainAdaptedMemory {

    JSONObject userSoul;

    JSONObject userMemory;

    String brainConversationId;
}
