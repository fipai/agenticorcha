package com.nxin.chatbot.llm.service.channel.zxh.support;

import com.nxin.chatbot.conversation.dto.TokenUsageDetail;
import lombok.extern.slf4j.Slf4j;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;

/**
 * ZXH2 通道 token_usage 与 END.token_total 一致性校验（仅 request 层，忽略 session）。
 */
@Slf4j
public final class Zxh2TokenUsageSupport {

    private Zxh2TokenUsageSupport() {
    }

    /**
     * 对比 token_usage 已记录的 request.total_tokens 与 END.token_total。
     * 模型名不一致时，若 total 相同则按值配对（如 deepseek-v4-flash ↔ ds-v4-flash）。
     */
    public static void compareWithEndTokenTotal(
            String questionId,
            Map<String, TokenUsageDetail> tokenUsageByModel,
            Map<String, Long> endTokenTotal) {
        if (tokenUsageByModel == null || tokenUsageByModel.isEmpty()) {
            return;
        }
        if (endTokenTotal == null || endTokenTotal.isEmpty()) {
            log.warn("[token-usage] zxh2 已记录 token_usage 但 END 无 token_total questionId={} models={}",
                    questionId, tokenUsageByModel.keySet());
            return;
        }

        Map<String, TokenUsageDetail> unmatchedUsage = new HashMap<>(tokenUsageByModel);
        Map<String, Long> unmatchedEnd = new HashMap<>(endTokenTotal);
        boolean hasMismatch = false;

        // 1. 模型名完全一致
        Iterator<Map.Entry<String, TokenUsageDetail>> usageIterator = unmatchedUsage.entrySet().iterator();
        while (usageIterator.hasNext()) {
            Map.Entry<String, TokenUsageDetail> entry = usageIterator.next();
            String model = entry.getKey();
            Long requestTotal = nullSafe(entry.getValue().getTotalTokens());
            if (!unmatchedEnd.containsKey(model)) {
                continue;
            }
            Long endTotal = nullSafe(unmatchedEnd.get(model));
            if (!Objects.equals(requestTotal, endTotal)) {
                hasMismatch = true;
                log.warn("[token-usage] zxh2 模型 token 不一致 questionId={} model={} requestTotal={} endTotal={}",
                        questionId, model, requestTotal, endTotal);
            }
            usageIterator.remove();
            unmatchedEnd.remove(model);
        }

        // 2. 模型名不同但 total 相同（上游别名）
        usageIterator = unmatchedUsage.entrySet().iterator();
        while (usageIterator.hasNext()) {
            Map.Entry<String, TokenUsageDetail> entry = usageIterator.next();
            String usageModel = entry.getKey();
            Long requestTotal = nullSafe(entry.getValue().getTotalTokens());
            String endModel = findEndModelByTotal(unmatchedEnd, requestTotal);
            if (endModel == null) {
                continue;
            }
            log.info("[token-usage] zxh2 model 名不一致但 total 一致 questionId={} usageModel={} endModel={} total={}",
                    questionId, usageModel, endModel, requestTotal);
            usageIterator.remove();
            unmatchedEnd.remove(endModel);
        }

        // 3. 仍未配对的模型
        for (Map.Entry<String, TokenUsageDetail> entry : unmatchedUsage.entrySet()) {
            hasMismatch = true;
            log.warn("[token-usage] zxh2 END token_total 缺少模型 questionId={} model={} requestTotal={}",
                    questionId, entry.getKey(), nullSafe(entry.getValue().getTotalTokens()));
        }
        for (Map.Entry<String, Long> entry : unmatchedEnd.entrySet()) {
            hasMismatch = true;
            log.warn("[token-usage] zxh2 token_usage 缺少 END 模型 questionId={} model={} endTotal={}",
                    questionId, entry.getKey(), nullSafe(entry.getValue()));
        }

        long requestSum = tokenUsageByModel.values().stream().mapToLong(d -> nullSafe(d.getTotalTokens())).sum();
        long endSum = endTokenTotal.values().stream().mapToLong(Zxh2TokenUsageSupport::nullSafe).sum();
        if (requestSum != endSum) {
            hasMismatch = true;
            log.warn("[token-usage] zxh2 总 token 不一致 questionId={} requestSum={} endSum={} requestModels={} endModels={}",
                    questionId, requestSum, endSum, tokenUsageByModel.keySet(), endTokenTotal.keySet());
        } else if (!hasMismatch) {
            log.info("[token-usage] zxh2 token_usage 与 END token_total 一致 questionId={} total={} usageModels={} endModels={}",
                    questionId, requestSum, tokenUsageByModel.keySet(), endTokenTotal.keySet());
        }
    }

    private static String findEndModelByTotal(Map<String, Long> endByModel, long total) {
        for (Map.Entry<String, Long> entry : endByModel.entrySet()) {
            if (nullSafe(entry.getValue()) == total) {
                return entry.getKey();
            }
        }
        return null;
    }

    static long nullSafe(Long value) {
        return value != null ? value : 0L;
    }
}
