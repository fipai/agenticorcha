package com.nxin.chatbot.conversation.service.impl;

import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.dao.ChatMessageTokenDao;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.conversation.dto.TokenUsageDetail;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.usagequota.service.UsageQuotaChecker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenUsageRecorderImplTest {

    @Mock
    private ChatMessageTokenDao chatMessageTokenDao;
    @Mock
    private ChatMessageHistoryDao chatMessageHistoryDao;
    @Mock
    private UsageQuotaChecker usageQuotaChecker;
    @InjectMocks
    private TokenUsageRecorderImpl tokenUsageRecorder;

    @Test
    void recordRequestUsage_insertsDetailAndRefreshesHistory() {
        WebhookVo vo = new WebhookVo();
        vo.setQuestionId("q1");
        vo.setConversationId("c1");
        vo.setEnterpriseId("ent-1");
        vo.setGroupId("bloc-1");

        ChatMessageHistory history = new ChatMessageHistory();
        history.setId(10L);
        history.setQuestionId("q1");
        history.setUserId(1L);
        history.setHumanCode("h1");
        history.setSystemId(1);
        when(chatMessageHistoryDao.selectBYQuestionId("q1")).thenReturn(history);
        when(chatMessageTokenDao.selectByQuestionIdAndModelName("q1", "deepseek-v4-flash")).thenReturn(null);
        when(chatMessageTokenDao.sumTokenNumByQuestionId("q1")).thenReturn(7410L);

        TokenUsageDetail detail = new TokenUsageDetail();
        detail.setModelName("deepseek-v4-flash");
        detail.setInputTokens(7372L);
        detail.setOutputTokens(38L);
        detail.setTotalTokens(7410L);
        detail.setChannelSource("zxh2");

        tokenUsageRecorder.recordRequestUsage(vo, detail);

        ArgumentCaptor<ChatMessageToken> captor = ArgumentCaptor.forClass(ChatMessageToken.class);
        verify(chatMessageTokenDao).insertSelective(captor.capture());
        assertEquals("ent-1", captor.getValue().getEnterpriseId());
        assertEquals("bloc-1", captor.getValue().getGroupId());
        verify(chatMessageHistoryDao).updateByPrimaryKeySelective(any(ChatMessageHistory.class));
        verify(chatMessageHistoryDao).updateTokenNumByQuestionId(any(ChatMessageHistory.class));
        verify(usageQuotaChecker).recordTokenUsage(eq("ent-1"), eq("bloc-1"), eq(7410L));
    }

    @Test
    void recordRequestUsage_updateSameTotal_shouldNotDoubleCountQuota() {
        WebhookVo vo = new WebhookVo();
        vo.setQuestionId("q1");
        vo.setEnterpriseId("ent-1");
        vo.setGroupId("bloc-1");

        ChatMessageHistory history = new ChatMessageHistory();
        history.setQuestionId("q1");
        history.setUserId(1L);
        history.setHumanCode("h1");
        history.setSystemId(1);

        ChatMessageToken existing = new ChatMessageToken();
        existing.setTokenNum(7410L);
        existing.setInputTokenNum(7372L);

        when(chatMessageHistoryDao.selectBYQuestionId("q1")).thenReturn(history);
        when(chatMessageTokenDao.selectByQuestionIdAndModelName("q1", "deepseek-v4-flash")).thenReturn(existing);
        when(chatMessageTokenDao.sumTokenNumByQuestionId("q1")).thenReturn(7410L);

        TokenUsageDetail detail = new TokenUsageDetail();
        detail.setModelName("deepseek-v4-flash");
        detail.setTotalTokens(7410L);
        detail.setInputTokens(7372L);
        detail.setOutputTokens(38L);

        tokenUsageRecorder.recordRequestUsage(vo, detail);

        verify(usageQuotaChecker, never()).recordTokenUsage(any(), any(), any(Long.class));
    }

    @Test
    void saveLegacyIfAbsent_shouldRecordQuotaDelta() {
        WebhookVo vo = new WebhookVo();
        vo.setQuestionId("q1");
        vo.setEnterpriseId("ent-1");
        vo.setGroupId("bloc-1");

        ChatMessageHistory history = new ChatMessageHistory();
        history.setQuestionId("q1");
        history.setUserId(1L);
        history.setHumanCode("h1");
        history.setRoleType(6);
        history.setSystemId(1);

        when(chatMessageTokenDao.selectByQuestionIdAndModelName("q1", "glm-4")).thenReturn(null);
        when(chatMessageTokenDao.sumTokenNumByQuestionId("q1")).thenReturn(8615L);

        Map<String, Long> legacy = new HashMap<>();
        legacy.put("glm-4", 8615L);

        tokenUsageRecorder.saveLegacyIfAbsent(vo, history, legacy);

        verify(usageQuotaChecker).recordTokenUsage(eq("ent-1"), eq("bloc-1"), eq(8615L));
    }

    @Test
    void saveLegacyIfAbsent_skipsWhenTokenNumAlreadyPresent() {
        WebhookVo vo = new WebhookVo();
        vo.setQuestionId("q1");

        ChatMessageHistory history = new ChatMessageHistory();
        history.setQuestionId("q1");

        ChatMessageToken existing = new ChatMessageToken();
        existing.setTokenNum(7410L);
        existing.setInputTokenNum(100L);
        when(chatMessageTokenDao.selectByQuestionIdAndModelName("q1", "glm-4")).thenReturn(existing);
        when(chatMessageTokenDao.sumTokenNumByQuestionId("q1")).thenReturn(7410L);

        Map<String, Long> legacy = new HashMap<>();
        legacy.put("glm-4", 999L);

        long total = tokenUsageRecorder.saveLegacyIfAbsent(vo, history, legacy);

        verify(chatMessageTokenDao, never()).insertSelective(any());
        verify(chatMessageTokenDao, never()).updateByPrimaryKeySelective(any());
        verify(usageQuotaChecker, never()).recordTokenUsage(any(), any(), any(Long.class));
        assertEquals(7410L, total);
    }

    @Test
    void saveLegacyIfAbsent_fillsZeroRowAndAcceptsIntegerMapValue() {
        WebhookVo vo = new WebhookVo();
        vo.setQuestionId("q1");
        vo.setEnterpriseId("ent-1");
        vo.setGroupId("bloc-1");

        ChatMessageHistory history = new ChatMessageHistory();
        history.setQuestionId("q1");
        history.setUserId(1L);
        history.setHumanCode("h1");
        history.setSystemId(1);

        ChatMessageToken existing = new ChatMessageToken();
        existing.setTokenNum(0L);
        when(chatMessageTokenDao.selectByQuestionIdAndModelName("q1", "deepseek-v4-pro")).thenReturn(existing);
        when(chatMessageTokenDao.sumTokenNumByQuestionId("q1")).thenReturn(8615L);

        @SuppressWarnings({"rawtypes", "unchecked"})
        Map legacy = new HashMap();
        legacy.put("deepseek-v4-pro", 8615);

        tokenUsageRecorder.saveLegacyIfAbsent(vo, history, legacy);

        ArgumentCaptor<ChatMessageToken> captor = ArgumentCaptor.forClass(ChatMessageToken.class);
        verify(chatMessageTokenDao).updateByPrimaryKeySelective(captor.capture());
        assertEquals(8615L, captor.getValue().getTokenNum());
        verify(usageQuotaChecker).recordTokenUsage(eq("ent-1"), eq("bloc-1"), eq(8615L));
    }

    @Test
    void recordRequestUsage_pendingFlush_writesAfterHistoryReady() {
        WebhookVo vo = new WebhookVo();
        vo.setQuestionId("q1");
        vo.setEnterpriseId("ent-1");
        vo.setGroupId("bloc-1");

        when(chatMessageHistoryDao.selectBYQuestionId("q1")).thenReturn(null);

        TokenUsageDetail detail = new TokenUsageDetail();
        detail.setModelName("deepseek-v4-pro");
        detail.setTotalTokens(8615L);
        detail.setInputTokens(8000L);
        detail.setOutputTokens(615L);

        tokenUsageRecorder.recordRequestUsage(vo, detail);
        verify(chatMessageTokenDao, never()).insertSelective(any());
        verify(usageQuotaChecker, never()).recordTokenUsage(any(), any(), any(Long.class));

        ChatMessageHistory history = new ChatMessageHistory();
        history.setQuestionId("q1");
        history.setUserId(1L);
        history.setHumanCode("h1");
        history.setSystemId(1);
        when(chatMessageTokenDao.selectByQuestionIdAndModelName("q1", "deepseek-v4-pro")).thenReturn(null);
        when(chatMessageTokenDao.sumTokenNumByQuestionId("q1")).thenReturn(8615L);

        tokenUsageRecorder.flushPending(vo, history);

        ArgumentCaptor<ChatMessageToken> captor = ArgumentCaptor.forClass(ChatMessageToken.class);
        verify(chatMessageTokenDao).insertSelective(captor.capture());
        assertEquals(8615L, captor.getValue().getTokenNum());
        verify(usageQuotaChecker).recordTokenUsage(eq("ent-1"), eq("bloc-1"), eq(8615L));
    }

    @Test
    void saveLegacyIfAbsent_persistsChannelSourceFromWebhookVo() {
        WebhookVo vo = new WebhookVo();
        vo.setQuestionId("q1");
        vo.setChannelSource("zxh2");

        ChatMessageHistory history = new ChatMessageHistory();
        history.setQuestionId("q1");
        history.setUserId(1L);
        history.setHumanCode("h1");
        history.setRoleType(6);
        history.setSystemId(1);

        when(chatMessageTokenDao.selectByQuestionIdAndModelName("q1", "glm-4")).thenReturn(null);
        when(chatMessageTokenDao.sumTokenNumByQuestionId("q1")).thenReturn(999L);

        Map<String, Long> legacy = new HashMap<>();
        legacy.put("glm-4", 999L);

        tokenUsageRecorder.saveLegacyIfAbsent(vo, history, legacy);

        ArgumentCaptor<ChatMessageToken> captor = ArgumentCaptor.forClass(ChatMessageToken.class);
        verify(chatMessageTokenDao).insertSelective(captor.capture());
        assertEquals("zxh2", captor.getValue().getChannelSource());
    }

    @Test
    void saveLegacyIfAbsent_fallsBackToRoleTypeWhenChannelSourceMissing() {
        WebhookVo vo = new WebhookVo();
        vo.setQuestionId("q1");

        ChatMessageHistory history = new ChatMessageHistory();
        history.setQuestionId("q1");
        history.setUserId(1L);
        history.setHumanCode("h1");
        history.setRoleType(1);
        history.setSystemId(1);

        when(chatMessageTokenDao.selectByQuestionIdAndModelName("q1", "glm-4")).thenReturn(null);
        when(chatMessageTokenDao.sumTokenNumByQuestionId("q1")).thenReturn(999L);

        Map<String, Long> legacy = new HashMap<>();
        legacy.put("glm-4", 999L);

        tokenUsageRecorder.saveLegacyIfAbsent(vo, history, legacy);

        ArgumentCaptor<ChatMessageToken> captor = ArgumentCaptor.forClass(ChatMessageToken.class);
        verify(chatMessageTokenDao).insertSelective(captor.capture());
        assertEquals("analytic", captor.getValue().getChannelSource());
    }

    @Test
    void resolveChannelSource_prefersWebhookOverDetail() {
        WebhookVo vo = new WebhookVo();
        vo.setChannelSource("fast");
        TokenUsageDetail detail = new TokenUsageDetail();
        detail.setChannelSource("zxh2");

        assertEquals("fast", TokenUsageRecorderImpl.resolveChannelSource(null, vo, detail));
    }
}
