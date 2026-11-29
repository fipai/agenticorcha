package com.fip.agenticorcha.console.integration.fip;

import java.util.Map;

/**
 * direct-llm 的一次成功应答。
 *
 * <p>{@code tokenTotal} 是 direct-llm {@code end} 帧里的 {@code token_total}，
 * 形如 {@code {"deepseek-chat": 268}}。它是「这次到底有没有真跑模型」的凭据：
 * mock 旁路的 {@code token_total} 是 {@code {"mock_chat_chars": N}}，
 * 与真调用机器可区分 —— 任务中心拒绝把 mock 产物当成 agent 结果上报。
 */
public record DirectLlmReply(
        String conversationId,
        String questionId,
        String reply,
        String contentType,
        Map<String, Object> tokenTotal) {
}
