package com.nxin.chatbot.schedule.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.conversation.dao.ChatMessageConversationDao;
import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.dto.ScheduleTaskRecordMessagePageRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskOperateRequest;
import com.nxin.chatbot.schedule.service.ScheduleTaskService;
import com.nxin.common.entity.SysResult;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScheduleTaskRecordControllerTest {

    @Mock
    private ScheduleTaskService scheduleTaskService;
    @Mock
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Mock
    private ChatMessageConversationDao chatMessageConversationDao;
    @Mock
    private ChatMessageHistoryDao chatMessageHistoryDao;

    @InjectMocks
    private ScheduleTaskRecordController controller;

    @Test
    void instanceMessages_shouldFailWhenMissingParams() {
        SysResult<?> res = controller.instanceMessages(null, new ScheduleTaskOperateRequest());
        Assertions.assertTrue(res.isFail());
    }

    @Test
    void instanceMessagesPage_shouldReturnEmptyWhenNoConversation() {
        ScheduleTaskRecordMessagePageRequest req = new ScheduleTaskRecordMessagePageRequest();
        req.setTaskInstanceId(1L);
        req.setOperatorUserId(2L);
        req.setPageNum(1);
        req.setPageSize(20);

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(1L);
        inst.setExecutorUserId(2L);
        inst.setResultConversationId(null);
        when(scheduleTaskInstanceDao.selectByIdAndExecutor(1L, 2L)).thenReturn(inst);

        SysResult<?> res = controller.instanceMessagesPage(null, req);
        Assertions.assertTrue(res.isSuccess());
        JSONObject data = (JSONObject) res.getData();
        Assertions.assertEquals(0, data.getIntValue("total"));
        Assertions.assertEquals(1, data.getIntValue("pageNum"));
        Assertions.assertEquals(20, data.getIntValue("pageSize"));
    }

    @Test
    void instanceMessagesPage_shouldReturnPagedList() {
        ScheduleTaskRecordMessagePageRequest req = new ScheduleTaskRecordMessagePageRequest();
        req.setTaskInstanceId(10L);
        req.setOperatorUserId(20L);
        req.setPageNum(2);
        req.setPageSize(5);

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(10L);
        inst.setExecutorUserId(20L);
        inst.setResultConversationId("c123");
        when(scheduleTaskInstanceDao.selectByIdAndExecutor(10L, 20L)).thenReturn(inst);
        ChatMessageConversation conversation = new ChatMessageConversation();
        conversation.setConversationId("c123");
        conversation.setConversationType(2);
        when(chatMessageConversationDao.selectByConversationId("c123")).thenReturn(conversation);
        when(chatMessageHistoryDao.getPortalChatSessionMessageListByConversationIdCountTotal(any())).thenReturn(8);
        when(chatMessageHistoryDao.getPortalChatSessionMessageListByConversationId(any()))
                .thenReturn(List.of(new ChatMessageHistory(), new ChatMessageHistory(), new ChatMessageHistory()));

        SysResult<?> res = controller.instanceMessagesPage(null, req);
        Assertions.assertTrue(res.isSuccess());
        JSONObject data = (JSONObject) res.getData();
        Assertions.assertEquals(8, data.getIntValue("total"));
        Assertions.assertEquals("c123", data.getString("resultConversationId"));
        @SuppressWarnings("unchecked")
        List<ChatMessageHistory> list = (List<ChatMessageHistory>) data.get("list");
        Assertions.assertEquals(3, list.size());
    }

    @Test
    void instanceMessagesPage_shouldFailWhenConversationTypeMismatch() {
        ScheduleTaskRecordMessagePageRequest req = new ScheduleTaskRecordMessagePageRequest();
        req.setTaskInstanceId(10L);
        req.setOperatorUserId(20L);
        req.setPageNum(1);
        req.setPageSize(20);

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setId(10L);
        inst.setExecutorUserId(20L);
        inst.setResultConversationId("c-not-task");
        when(scheduleTaskInstanceDao.selectByIdAndExecutor(10L, 20L)).thenReturn(inst);
        ChatMessageConversation conversation = new ChatMessageConversation();
        conversation.setConversationId("c-not-task");
        conversation.setConversationType(1);
        when(chatMessageConversationDao.selectByConversationId("c-not-task")).thenReturn(conversation);

        SysResult<?> res = controller.instanceMessagesPage(null, req);
        Assertions.assertTrue(res.isFail());
    }

}
