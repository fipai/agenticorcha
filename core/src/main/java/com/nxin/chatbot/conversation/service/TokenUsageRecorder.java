package com.nxin.chatbot.conversation.service;

import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.dto.TokenUsageDetail;
import com.nxin.chatbot.rasa.vo.WebhookVo;

import java.util.List;
import java.util.Map;

public interface TokenUsageRecorder {

    /**
     * 写入 request 层 token 明细（upsert）。history 尚未入库时暂存，待 {@link #flushPending} 补写。
     */
    void recordRequestUsage(WebhookVo webhookVo, TokenUsageDetail detail);

    /**
     * 将 {@link #recordRequestUsage} 在 history 未就绪时暂存的明细写入。
     * 回复落库时必须调用，避免 token_usage 早于 history 导致 Token/控额全为 0。
     */
    void flushPending(WebhookVo webhookVo, ChatMessageHistory history);

    /**
     * 旧版 token_total：仅当尚无同 question+model 有效总量时写入。
     * Map 值兼容 Fastjson 的 Integer/Long/BigDecimal。
     *
     * @return 汇总 token_num
     */
    long saveLegacyIfAbsent(WebhookVo webhookVo, ChatMessageHistory history, Map<String, Long> tokens);

    /**
     * 从 legacy 明细列表写入（ZXH2 END 前已解析）。
     */
    void saveLegacyDetailsIfAbsent(WebhookVo webhookVo, ChatMessageHistory history, List<TokenUsageDetail> details);

    /**
     * 按问题汇总 token_num。
     */
    long sumTokenNumByQuestionId(String questionId);
}
