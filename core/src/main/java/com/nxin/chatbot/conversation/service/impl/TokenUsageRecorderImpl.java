package com.nxin.chatbot.conversation.service.impl;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.dao.ChatMessageTokenDao;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.conversation.dto.TokenUsageDetail;
import com.nxin.chatbot.conversation.service.TokenUsageRecorder;
import com.nxin.chatbot.conversation.support.ConversationOrgAttrsSupport;
import com.nxin.chatbot.llm.support.ResolvedChannelSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.usagequota.service.UsageQuotaChecker;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class TokenUsageRecorderImpl implements TokenUsageRecorder {

    @Resource
    private ChatMessageTokenDao chatMessageTokenDao;
    @Resource
    private ChatMessageHistoryDao chatMessageHistoryDao;
    @Resource
    private UsageQuotaChecker usageQuotaChecker;

    /** token_usage 可能早于 history 异步入库，按 questionId 暂存。 */
    private final ConcurrentHashMap<String, List<TokenUsageDetail>> pendingByQuestionId = new ConcurrentHashMap<>();

    @Override
    public void recordRequestUsage(WebhookVo webhookVo, TokenUsageDetail detail) {
        if (webhookVo == null || detail == null || StringUtils.isBlank(detail.getModelName())) {
            return;
        }
        if (nullSafe(detail.getTotalTokens()) <= 0
                && nullSafe(detail.getInputTokens()) <= 0
                && nullSafe(detail.getOutputTokens()) <= 0) {
            return;
        }
        ChatMessageHistory history = StringUtils.isBlank(webhookVo.getQuestionId())
                ? null
                : chatMessageHistoryDao.selectBYQuestionId(webhookVo.getQuestionId());
        if (history == null) {
            stashPending(webhookVo.getQuestionId(), detail);
            log.warn("[token-usage] history 未就绪，已暂存 questionId={} model={} total={}",
                    webhookVo.getQuestionId(), detail.getModelName(), detail.getTotalTokens());
            return;
        }
        upsertDetail(history, webhookVo, detail, true);
        refreshHistoryTokenNum(history.getQuestionId());
    }

    @Override
    public void flushPending(WebhookVo webhookVo, ChatMessageHistory history) {
        if (history == null || StringUtils.isBlank(history.getQuestionId())) {
            return;
        }
        List<TokenUsageDetail> pending = pendingByQuestionId.remove(history.getQuestionId());
        if (pending == null || pending.isEmpty()) {
            return;
        }
        for (TokenUsageDetail detail : pending) {
            if (detail == null || StringUtils.isBlank(detail.getModelName())) {
                continue;
            }
            upsertDetail(history, webhookVo, detail, true);
        }
        refreshHistoryTokenNum(history.getQuestionId());
    }

    @Override
    public long saveLegacyIfAbsent(WebhookVo webhookVo, ChatMessageHistory history, Map<String, Long> tokens) {
        if (history == null) {
            return 0L;
        }
        flushPending(webhookVo, history);
        if (tokens == null || tokens.isEmpty()) {
            return sumTokenNumByQuestionId(history.getQuestionId());
        }
        @SuppressWarnings("rawtypes")
        Map rawTokens = tokens;
        for (Object rawEntry : rawTokens.entrySet()) {
            Map.Entry<?, ?> entry = (Map.Entry<?, ?>) rawEntry;
            if (entry.getKey() == null) {
                continue;
            }
            long total = toLong(entry.getValue());
            if (total <= 0) {
                continue;
            }
            String modelName = String.valueOf(entry.getKey());
            ChatMessageToken existing = chatMessageTokenDao.selectByQuestionIdAndModelName(
                    history.getQuestionId(), modelName);
            if (existing != null && nullSafe(existing.getTokenNum()) > 0) {
                continue;
            }
            TokenUsageDetail detail = new TokenUsageDetail();
            detail.setModelName(modelName);
            detail.setTotalTokens(total);
            detail.setInputTokens(0L);
            detail.setOutputTokens(0L);
            detail.setCacheHitTokens(0L);
            detail.setCacheMissTokens(0L);
            detail.setCacheWriteTokens(0L);
            upsertDetail(history, webhookVo, detail, false);
        }
        refreshHistoryTokenNum(history.getQuestionId());
        return sumTokenNumByQuestionId(history.getQuestionId());
    }

    @Override
    public void saveLegacyDetailsIfAbsent(WebhookVo webhookVo, ChatMessageHistory history, List<TokenUsageDetail> details) {
        if (history == null || details == null || details.isEmpty()) {
            return;
        }
        flushPending(webhookVo, history);
        for (TokenUsageDetail detail : details) {
            if (detail == null || StringUtils.isBlank(detail.getModelName())) {
                continue;
            }
            ChatMessageToken existing = chatMessageTokenDao.selectByQuestionIdAndModelName(
                    history.getQuestionId(), detail.getModelName());
            if (existing != null && nullSafe(existing.getTokenNum()) > 0) {
                continue;
            }
            upsertDetail(history, webhookVo, detail, false);
        }
        refreshHistoryTokenNum(history.getQuestionId());
    }

    @Override
    public long sumTokenNumByQuestionId(String questionId) {
        if (StringUtils.isBlank(questionId)) {
            return 0L;
        }
        Long sum = chatMessageTokenDao.sumTokenNumByQuestionId(questionId);
        return sum != null ? sum : 0L;
    }

    private void stashPending(String questionId, TokenUsageDetail detail) {
        if (StringUtils.isBlank(questionId) || detail == null) {
            return;
        }
        pendingByQuestionId
                .computeIfAbsent(questionId, key -> Collections.synchronizedList(new ArrayList<>()))
                .add(detail);
    }

    private void upsertDetail(ChatMessageHistory history, WebhookVo webhookVo, TokenUsageDetail detail, boolean detailed) {
        if (ConversationOrgAttrsSupport.fillHistoryIfBlank(history, webhookVo) && history.getId() != null) {
            ChatMessageHistory orgUpdate = new ChatMessageHistory();
            orgUpdate.setId(history.getId());
            orgUpdate.setEnterpriseId(history.getEnterpriseId());
            orgUpdate.setGroupId(history.getGroupId());
            chatMessageHistoryDao.updateByPrimaryKeySelective(orgUpdate);
        }
        ChatMessageToken row = chatMessageTokenDao.selectByQuestionIdAndModelName(
                history.getQuestionId(), detail.getModelName());
        boolean insert = row == null;
        if (insert) {
            row = new ChatMessageToken();
            row.setUserId(history.getUserId());
            row.setHumanCode(history.getHumanCode());
            row.setRoleType(history.getRoleType());
            row.setConversationId(webhookVo != null && StringUtils.isNotBlank(webhookVo.getConversationId())
                    ? webhookVo.getConversationId() : history.getConversationId());
            row.setQuestionId(history.getQuestionId());
            row.setModelName(detail.getModelName());
            row.setSystemId(history.getSystemId());
            row.setStatus(true);
            row.setCreateTime(history.getCreateTime());
        }
        long previousTotal = insert ? 0L : nullSafe(row.getTokenNum());
        long incomingTotal = nullSafe(detail.getTotalTokens());
        if (incomingTotal <= 0) {
            incomingTotal = nullSafe(detail.getInputTokens()) + nullSafe(detail.getOutputTokens());
        }
        if (incomingTotal <= 0 && previousTotal <= 0) {
            log.debug("[token-usage] skip zero questionId={} model={}", history.getQuestionId(), detail.getModelName());
            return;
        }
        long newTotal = Math.max(previousTotal, incomingTotal);
        row.setTokenNum(newTotal);
        if (detailed) {
            row.setInputTokenNum(nullSafe(detail.getInputTokens()));
            row.setOutputTokenNum(nullSafe(detail.getOutputTokens()));
            row.setCacheHitTokenNum(nullSafe(detail.getCacheHitTokens()));
            row.setCacheMissTokenNum(nullSafe(detail.getCacheMissTokens()));
            row.setCacheWriteTokenNum(nullSafe(detail.getCacheWriteTokens()));
            row.setThreadId(StringUtils.trimToEmpty(detail.getThreadId()));
        }
        applyChannelSource(row, history, webhookVo, detail);
        ConversationOrgAttrsSupport.applyToToken(row, webhookVo, history, insert);
        if (insert) {
            chatMessageTokenDao.insertSelective(row);
        } else {
            chatMessageTokenDao.updateByPrimaryKeySelective(row);
        }
        syncQuotaDelta(webhookVo, history, previousTotal, newTotal);
        log.info("[token-usage] {} questionId={} model={} total={} quotaDelta={} enterpriseId={} groupId={}",
                insert ? "insert" : "update", history.getQuestionId(), detail.getModelName(), newTotal,
                Math.max(0L, newTotal - previousTotal),
                row.getEnterpriseId(), row.getGroupId());
    }

    private void syncQuotaDelta(WebhookVo webhookVo, ChatMessageHistory history,
                                long previousTotal, long newTotal) {
        long delta = newTotal - previousTotal;
        if (delta <= 0 || history == null) {
            return;
        }
        usageQuotaChecker.recordTokenUsage(resolveEnterpriseId(webhookVo, history), resolveGroupId(webhookVo, history), delta);
    }

    private static String resolveEnterpriseId(WebhookVo webhookVo, ChatMessageHistory history) {
        if (webhookVo != null && StringUtils.isNotBlank(webhookVo.getEnterpriseId())) {
            return webhookVo.getEnterpriseId();
        }
        return history != null ? history.getEnterpriseId() : null;
    }

    private static String resolveGroupId(WebhookVo webhookVo, ChatMessageHistory history) {
        if (webhookVo != null && StringUtils.isNotBlank(webhookVo.getGroupId())) {
            return webhookVo.getGroupId();
        }
        return history != null ? history.getGroupId() : null;
    }

    private void refreshHistoryTokenNum(String questionId) {
        long total = sumTokenNumByQuestionId(questionId);
        ChatMessageHistory update = new ChatMessageHistory();
        update.setQuestionId(questionId);
        update.setTokenNum((int) Math.min(total, Integer.MAX_VALUE));
        chatMessageHistoryDao.updateTokenNumByQuestionId(update);
    }

    private static void applyChannelSource(
            ChatMessageToken row,
            ChatMessageHistory history,
            WebhookVo webhookVo,
            TokenUsageDetail detail) {
        if (StringUtils.isNotBlank(row.getChannelSource())) {
            return;
        }
        String channelSource = resolveChannelSource(history, webhookVo, detail);
        if (StringUtils.isNotBlank(channelSource)) {
            row.setChannelSource(channelSource);
        }
    }

    static String resolveChannelSource(
            ChatMessageHistory history,
            WebhookVo webhookVo,
            TokenUsageDetail detail) {
        if (webhookVo != null && StringUtils.isNotBlank(webhookVo.getChannelSource())) {
            return webhookVo.getChannelSource().trim();
        }
        if (detail != null && StringUtils.isNotBlank(detail.getChannelSource())) {
            return detail.getChannelSource().trim();
        }
        if (history != null && history.getRoleType() != null) {
            return ResolvedChannelSupport.resolveChannelSource(history.getRoleType().byteValue());
        }
        return "legacy";
    }

    private static long toLong(Object val) {
        if (val == null) {
            return 0L;
        }
        if (val instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(val.toString().trim());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private static long nullSafe(Long val) {
        return val != null ? val : 0L;
    }
}
