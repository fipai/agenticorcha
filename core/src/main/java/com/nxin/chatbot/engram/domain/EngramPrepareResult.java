package com.nxin.chatbot.engram.domain;

import com.alibaba.fastjson2.JSONObject;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * {@link com.nxin.chatbot.engram.service.EngramMemoryOrchestrator#prepareTurn} 读侧结果。
 * OpenClaw 写入 {@code instructions}；ZXH2 写入 {@code agent_data}。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EngramPrepareResult {

    /** 本轮是否参与 Engram（命中缓存或 AI 大脑读侧） */
    private boolean inject;

    private JSONObject userSoul;

    private JSONObject userMemory;

    public static EngramPrepareResult none() {
        return new EngramPrepareResult(false, null, null);
    }

    public static EngramPrepareResult of(JSONObject userSoul, JSONObject userMemory) {
        return new EngramPrepareResult(true, userSoul, userMemory);
    }
}
