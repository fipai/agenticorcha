package com.nxin.chatbot.conversation.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.conversation.dao.ChatMessageConversationDao;
import com.nxin.chatbot.conversation.dao.ChatMessageConversationGroupDao;
import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.dao.ChatMessageTokenDao;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.service.TokenUsageRecorder;
import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.engram.service.EngramMemoryOrchestrator;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.schedule.dao.ScheduleTaskDefDao;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.znt.service.ZntService;
import com.nxin.common.entity.SysResult;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatMessageServiceImplTest {

    @Mock
    private ChatMessageHistoryDao chatMessageHistoryDao;
    @Mock
    private ChatMessageTokenDao chatMessageTokenDao;
    @Mock
    private ChatMessageConversationDao chatMessageConversationDao;
    @Mock
    private ChatMessageConversationGroupDao chatMessageConversationGroupDao;
    @Mock
    private DigitalHumanService digitalHumanService;
    @Mock
    private RedisCache redisCache;
    @Mock
    private ZntService zntService;
    @Mock
    private SensitiveWordService sensitiveWordService;
    @Mock
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Mock
    private ScheduleTaskDefDao scheduleTaskDefDao;
    @Mock
    private TokenUsageRecorder tokenUsageRecorder;
    @Mock
    private EngramMemoryOrchestrator engramMemoryOrchestrator;

    @InjectMocks
    private ChatMessageServiceImpl chatMessageService;

    @Test
    void getTaskHistorySessionList_shouldReturnConversationAndTaskInfo() {
        ChatMessageConversation req = new ChatMessageConversation();
        req.setUserId(100L);
        req.setPageNum(0);
        req.setPageSize(20);

        ChatMessageConversation c1 = new ChatMessageConversation();
        c1.setConversationId("conv-1");
        c1.setTitle("历史任务会话1");
        c1.setConversationType(2);
        c1.setUnreadCount(1);
        when(chatMessageConversationDao.countTaskConversationByUser(any())).thenReturn(1);
        when(chatMessageConversationDao.listTaskConversationByUser(any())).thenReturn(List.of(c1));
        when(chatMessageConversationDao.listUnreadTaskConversationIdsByUser(any())).thenReturn(List.of("conv-1"));

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(201L);
        inst.setTaskDefId(301L);
        inst.setResultConversationId("conv-1");
        inst.setStatus(3);
        when(scheduleTaskInstanceDao.selectLatestByConversationIdsAndExecutor(any(), any())).thenReturn(List.of(inst));

        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setId(301L);
        def.setTaskName("日报任务");
        def.setStatus(1);
        when(scheduleTaskDefDao.selectByIds(any())).thenReturn(List.of(def));

        SysResult<?> res = chatMessageService.getTaskHistorySessionList(req);
        Assertions.assertTrue(res.isSuccess());
        JSONObject data = (JSONObject) res.getData();
        Assertions.assertEquals(1, data.getIntValue("countTotal"));
        Assertions.assertEquals(1, data.getIntValue("unreadCount"));
        JSONObject first = data.getJSONArray("list").getJSONObject(0);
        Assertions.assertEquals("conv-1", first.getString("conversationId"));
        Assertions.assertEquals("日报任务", first.getString("taskName"));
    }

    @Test
    void getPortalChatSessionList_shouldIncludeAisiclawPushConversationType() {
        ChatMessageConversation req = new ChatMessageConversation();
        req.setUserId(100L);
        req.setHumanCode("dh02026042114360001");
        req.setPageNum(0);
        req.setPageSize(20);

        ChatMessageConversation pushCon = new ChatMessageConversation();
        pushCon.setConversationId("push-conv-1");
        pushCon.setTitle("爱思claw信息推送");
        pushCon.setConversationType(ConversationType.AISICLAW_PUSH.getCode());
        when(chatMessageConversationDao.getPortalChatSessionListCountTotal(any())).thenReturn(1);
        when(chatMessageConversationDao.getPortalChatSessionList(any())).thenReturn(List.of(pushCon));
        when(chatMessageConversationDao.getUnreadConversationIdList(any())).thenReturn(List.of("push-conv-1"));

        SysResult<?> res = chatMessageService.getPortalChatSessionList(req);
        Assertions.assertTrue(res.isSuccess());
        JSONObject data = (JSONObject) res.getData();
        Assertions.assertEquals(1, data.getIntValue("countTotal"));
        ChatMessageConversation first = data.getJSONArray("list").getObject(0, ChatMessageConversation.class);
        Assertions.assertEquals(3, first.getConversationType());
    }

    @Test
    void getPortalChatSessionList_shouldApplyExcludeConversationIds() {
        ChatMessageConversation req = new ChatMessageConversation();
        req.setUserId(100L);
        req.setHumanCode("dh02026042114360001");
        req.setExcludeConversationIdList(List.of("conv-exclude-1"));
        req.setPageNum(0);
        req.setPageSize(20);

        when(chatMessageConversationDao.getPortalChatSessionListCountTotal(any())).thenReturn(0);
        when(chatMessageConversationDao.getUnreadConversationIdList(any())).thenReturn(List.of());

        SysResult<?> res = chatMessageService.getPortalChatSessionList(req);
        Assertions.assertTrue(res.isSuccess());
        Assertions.assertEquals(List.of("conv-exclude-1"), req.getParams().get("excludeConversationIdList"));
    }

    @Test
    void getPortalChatSessionDetail_shouldReturnOwnedConversation() {
        ChatMessageConversation req = new ChatMessageConversation();
        req.setConversationId("conv-1");
        req.setUserId(100L);

        ChatMessageConversation conversation = new ChatMessageConversation();
        conversation.setConversationId("conv-1");
        conversation.setUserId(100L);
        conversation.setTitle("会话详情");
        when(chatMessageConversationDao.selectByConversationId("conv-1")).thenReturn(conversation);

        SysResult<?> res = chatMessageService.getPortalChatSessionDetail(req);

        Assertions.assertTrue(res.isSuccess());
        Assertions.assertEquals(conversation, res.getData());
    }

    @Test
    void getPortalChatSessionDetail_shouldRejectOtherUsersConversation() {
        ChatMessageConversation req = new ChatMessageConversation();
        req.setConversationId("conv-1");
        req.setUserId(100L);

        ChatMessageConversation conversation = new ChatMessageConversation();
        conversation.setConversationId("conv-1");
        conversation.setUserId(200L);
        when(chatMessageConversationDao.selectByConversationId("conv-1")).thenReturn(conversation);

        SysResult<?> res = chatMessageService.getPortalChatSessionDetail(req);

        Assertions.assertFalse(res.isSuccess());
        Assertions.assertEquals("无权查看会话", res.getMsg());
    }

    @Test
    void batchDeletePortalChatSession_shouldFailWhenConversationIdsMissing() {
        ChatMessageConversation req = new ChatMessageConversation();
        req.setParams(new HashMap<>());
        req.getParams().put("userId", "100");

        SysResult<?> res = chatMessageService.batchDeletePortalChatSession(req);
        Assertions.assertFalse(res.isSuccess());
        Assertions.assertEquals("参数错误:conversationIds不能为空", res.getMsg());
    }

    @Test
    void batchDeletePortalChatSession_shouldDeleteOwnedSessions() {
        ChatMessageConversation req = new ChatMessageConversation();
        Map<String, Object> params = new HashMap<>();
        params.put("userId", "100");
        params.put("conversationIds", List.of("conv-1", "conv-2"));
        req.setParams(params);

        ChatMessageConversation exist = new ChatMessageConversation();
        exist.setUserId(100L);
        exist.setSystemId(1);
        exist.setGroupId(0L);
        when(chatMessageConversationDao.selectByConversationId("conv-1")).thenReturn(exist);
        when(chatMessageConversationDao.selectDistinctGroupIdsByConversationIds(any())).thenReturn(List.of(0L));
        when(chatMessageConversationDao.batchDeleteByConversationIds(any())).thenReturn(2);
        when(redisCache.increment(any())).thenReturn(1L);

        SysResult<?> res = chatMessageService.batchDeletePortalChatSession(req);
        Assertions.assertTrue(res.isSuccess());
        JSONObject data = (JSONObject) res.getData();
        Assertions.assertEquals(2, data.getIntValue("successCount"));
        verify(chatMessageConversationDao).batchDeleteByConversationIds(any());
    }

    @Test
    void asyncSaveChatMessageHistory_shouldSkipInsertWhenQuestionIdExists() {
        ChatMessageHistory incoming = new ChatMessageHistory();
        incoming.setQuestionId("q-dup-1");
        incoming.setConversationId("conv-dup");

        ChatMessageHistory existing = new ChatMessageHistory();
        existing.setId(99L);
        existing.setQuestionId("q-dup-1");
        existing.setConversationId("conv-dup");
        when(chatMessageHistoryDao.selectBYQuestionId("q-dup-1")).thenReturn(existing);

        chatMessageService.asyncSaveChatMessageHistory(incoming);

        verify(chatMessageHistoryDao, never()).insertSelective(any());
        verify(redisCache).setCacheObject(anyString(), eq(99L), anyLong(), any());
    }

    @Test
    void asyncSaveChatMessageHistory_shouldInsertWhenQuestionIdAbsent() {
        ChatMessageHistory incoming = new ChatMessageHistory();
        incoming.setQuestionId("q-new-1");
        incoming.setConversationId("conv-new");
        incoming.setId(101L);

        when(chatMessageHistoryDao.selectBYQuestionId("q-new-1")).thenReturn(null);
        when(redisCache.setCacheObjectIfAbsent(anyString(), any(), anyLong(), any())).thenReturn(true);
        when(chatMessageHistoryDao.insertSelective(incoming)).thenReturn(1);

        ChatMessageConversation conversation = new ChatMessageConversation();
        conversation.setConversationId("conv-new");
        conversation.setUserMessageCount(0);
        conversation.setMessageTotal(0);
        when(chatMessageConversationDao.selectByConversationId("conv-new")).thenReturn(conversation);

        chatMessageService.asyncSaveChatMessageHistory(incoming);

        verify(chatMessageHistoryDao).insertSelective(incoming);
        verify(redisCache).setCacheObject(anyString(), eq(101L), anyLong(), any());
    }

    @Test
    void asyncUpdateReply_shouldFallbackWhenRedisHistoryIdMissing() {
        String questionId = "q-fallback-1";
        ChatMessageHistory history = userOnlyHistory(questionId);
        when(redisCache.getCacheObject(RedisConstants.getChatChannelQuestionKey(questionId))).thenReturn(999L);
        when(chatMessageHistoryDao.selectByPrimaryKey(999L)).thenReturn(null);
        when(chatMessageHistoryDao.selectBYQuestionId(questionId)).thenReturn(history);
        when(chatMessageHistoryDao.updateByPrimaryKeySelective(any())).thenReturn(1);
        when(tokenUsageRecorder.sumTokenNumByQuestionId(questionId)).thenReturn(0L);

        WebhookVo vo = new WebhookVo();
        vo.setQuestionId(questionId);
        vo.setConversationId("conv-fallback");
        vo.setCode("dh001");

        chatMessageService.asyncUpdateReplyToChatMessageHistory(vo, "assistant reply", "text", null, null);

        verify(chatMessageHistoryDao).selectBYQuestionId(questionId);
        verify(chatMessageHistoryDao).updateByPrimaryKeySelective(any());
    }

    @Test
    void asyncUpdateReply_shouldRetryUntilHistoryAppears() {
        String questionId = "q-retry-1";
        ChatMessageHistory history = userOnlyHistory(questionId);
        when(redisCache.getCacheObject(anyString())).thenReturn(null);
        when(chatMessageHistoryDao.selectBYQuestionId(questionId))
                .thenReturn(null)
                .thenReturn(null)
                .thenReturn(history);
        when(chatMessageHistoryDao.updateByPrimaryKeySelective(any())).thenReturn(1);
        when(tokenUsageRecorder.sumTokenNumByQuestionId(questionId)).thenReturn(0L);

        WebhookVo vo = new WebhookVo();
        vo.setQuestionId(questionId);
        vo.setConversationId("conv-retry");
        vo.setCode("dh001");

        chatMessageService.asyncUpdateReplyToChatMessageHistory(vo, "delayed reply", "text", null, null);

        verify(chatMessageHistoryDao, org.mockito.Mockito.atLeast(3)).selectBYQuestionId(questionId);
        verify(chatMessageHistoryDao).updateByPrimaryKeySelective(any());
    }

    @Test
    void getInternalChatSessionMessageList_shouldRequireConversationId() {
        SysResult<?> res = chatMessageService.getInternalChatSessionMessageList(new ChatMessageConversation());
        Assertions.assertFalse(res.isSuccess());
        Assertions.assertEquals("参数错误:conversationId不能为空", res.getMsg());
    }

    @Test
    void getInternalChatSessionMessageList_shouldApplyEndTimestampWithoutUpdatingReadStatus() {
        ChatMessageConversation req = new ChatMessageConversation();
        req.setConversationId("conv-1");
        req.setUserId(100L);
        req.setEndTimestamp(1_720_000_000_000L);
        req.setPageNum(0);
        req.setPageSize(20);

        ChatMessageHistory history = userOnlyHistory("q-1");
        when(chatMessageHistoryDao.getPortalChatSessionMessageListByConversationIdCountTotal(any())).thenReturn(1);
        when(chatMessageHistoryDao.getPortalChatSessionMessageListByConversationId(any())).thenReturn(List.of(history));

        SysResult<?> res = chatMessageService.getInternalChatSessionMessageList(req);
        Assertions.assertTrue(res.isSuccess());
        Assertions.assertEquals(1_720_000_000_000L, req.getParams().get("endTimestamp"));
        Assertions.assertNull(req.getUserId());
        verify(chatMessageConversationDao, never()).selectByConversationId(anyString());
        verify(chatMessageConversationDao, never()).updateByPrimaryKeySelective(any());
    }

    private static ChatMessageHistory userOnlyHistory(String questionId) {
        ChatMessageHistory history = new ChatMessageHistory();
        history.setId(10L);
        history.setQuestionId(questionId);
        history.setConversationId("conv-1");
        history.setContent("[{\"role\":\"user\",\"content\":\"hello\"}]");
        return history;
    }
}
