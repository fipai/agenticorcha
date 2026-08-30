package com.nxin.chatbot.conversation.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversationSessionContextServiceImplTest {

    @Mock
    private ChatMessageHistoryDao chatMessageHistoryDao;

    @InjectMocks
    private ConversationSessionContextServiceImpl conversationSessionContextService;

    @Test
    void buildUserChatsPrefix_shouldReturnEmptyWhenFlagMissing() {
        WebhookVo webhookVo = webhookWithMsgInput("{\"functionCode\":\"demo\"}");
        webhookVo.setConversationId("C001");

        JSONArray prefix = conversationSessionContextService.buildUserChatsPrefix(webhookVo);

        Assertions.assertTrue(prefix.isEmpty());
    }

    @Test
    void buildUserChatsPrefix_shouldUseHistoryUserItemAsIs() {
        WebhookVo webhookVo = webhookWithMsgInput("{\"appendSessionContentType\":1}");
        webhookVo.setConversationId("C001");
        webhookVo.setQuestionId("Q-current");
        webhookVo.setBoId("9999999");

        String content = "[{\"userId\":\"1787394\",\"userName\":\"张三\",\"role\":\"user\",\"type\":\"text\",\"content\":\"112112\"}]";
        ChatMessageHistory row = history("Q-1", "user", content);
        when(chatMessageHistoryDao.selectRecentByConversationIdDesc(eq("C001"), eq("Q-current"), eq(10)))
                .thenReturn(List.of(row));

        JSONArray prefix = conversationSessionContextService.buildUserChatsPrefix(webhookVo);

        JSONObject item = prefix.getJSONObject(0);
        Assertions.assertEquals("1787394", item.getString("userId"));
        Assertions.assertEquals("张三", item.getString("userName"));
        Assertions.assertEquals("text", item.getString("type"));
        Assertions.assertEquals("112112", item.getString("content"));
        Assertions.assertNotEquals("9999999", item.getString("userId"));
    }

    @Test
    void buildUserChatsPrefix_shouldKeepOnlyFieldsFromHistoryWhenSparse() {
        WebhookVo webhookVo = webhookWithMsgInput("{\"appendSessionContentType\":1}");
        webhookVo.setConversationId("C001");
        webhookVo.setQuestionId("Q-current");
        webhookVo.setBoId("1787394");

        ChatMessageHistory row = history("Q-1", "user", "[{\"role\":\"user\",\"content\":\"只有内容\"}]");
        when(chatMessageHistoryDao.selectRecentByConversationIdDesc(eq("C001"), eq("Q-current"), eq(10)))
                .thenReturn(List.of(row));

        JSONArray prefix = conversationSessionContextService.buildUserChatsPrefix(webhookVo);

        JSONObject item = prefix.getJSONObject(0);
        Assertions.assertEquals("user", item.getString("role"));
        Assertions.assertEquals("只有内容", item.getString("content"));
        Assertions.assertNull(item.getString("userId"));
        Assertions.assertNull(item.getString("userName"));
        Assertions.assertNull(item.getString("type"));
    }

    @Test
    void buildUserChatsPrefix_shouldStopAtHumanWithoutIncludingHumanRow() {
        WebhookVo webhookVo = webhookWithMsgInput("{\"appendSessionContentType\":1}");
        webhookVo.setConversationId("C001");
        webhookVo.setQuestionId("Q-current");

        ChatMessageHistory row1 = history("Q-3", "user", "[{\"role\":\"user\",\"content\":\"第三轮问\"}]");
        ChatMessageHistory row2 = history("Q-2", "human", "[{\"role\":\"user\",\"content\":\"第二轮问\"},{\"role\":\"assistant\",\"content\":\"第二轮答\"}]");
        when(chatMessageHistoryDao.selectRecentByConversationIdDesc(eq("C001"), eq("Q-current"), eq(10)))
                .thenReturn(List.of(row1, row2));

        JSONArray prefix = conversationSessionContextService.buildUserChatsPrefix(webhookVo);

        Assertions.assertEquals(1, prefix.size());
        Assertions.assertEquals("第三轮问", prefix.getJSONObject(0).getString("content"));
    }

    @Test
    void buildUserChatsPrefix_shouldReturnChronologicalOrder() {
        WebhookVo webhookVo = webhookWithMsgInput("{\"appendSessionContentType\":1}");
        webhookVo.setConversationId("C001");
        webhookVo.setQuestionId("Q-current");

        ChatMessageHistory row1 = history("Q-3", "user", "[{\"role\":\"user\",\"content\":\"问3\"}]");
        ChatMessageHistory row2 = history("Q-2", "user", "[{\"role\":\"user\",\"content\":\"问2\"}]");
        ChatMessageHistory row3 = history("Q-1", "human", "[{\"role\":\"assistant\",\"content\":\"答1\"}]");
        when(chatMessageHistoryDao.selectRecentByConversationIdDesc(eq("C001"), eq("Q-current"), eq(10)))
                .thenReturn(List.of(row1, row2, row3));

        JSONArray prefix = conversationSessionContextService.buildUserChatsPrefix(webhookVo);

        Assertions.assertEquals(2, prefix.size());
        Assertions.assertEquals("问2", prefix.getJSONObject(0).getString("content"));
        Assertions.assertEquals("问3", prefix.getJSONObject(1).getString("content"));
    }

    @Test
    void buildUserChatsPrefix_shouldReturnEmptyWhenNewestRowIsHuman() {
        WebhookVo webhookVo = webhookWithMsgInput("{\"appendSessionContentType\":1}");
        webhookVo.setConversationId("C001");
        webhookVo.setQuestionId("Q-current");

        ChatMessageHistory row1 = history("Q-2", "human", "[{\"role\":\"assistant\",\"content\":\"上一轮回复\"}]");
        when(chatMessageHistoryDao.selectRecentByConversationIdDesc(eq("C001"), eq("Q-current"), eq(10)))
                .thenReturn(List.of(row1));

        JSONArray prefix = conversationSessionContextService.buildUserChatsPrefix(webhookVo);

        Assertions.assertTrue(prefix.isEmpty());
    }

    @Test
    void buildUserChatsPrefix_shouldCapAtTenRowsWhenNoHumanBoundary() {
        WebhookVo webhookVo = webhookWithMsgInput("{\"appendSessionContentType\":1}");
        webhookVo.setConversationId("C001");
        webhookVo.setQuestionId("Q-current");

        List<ChatMessageHistory> rows = new java.util.ArrayList<>();
        for (int i = 10; i >= 1; i--) {
            rows.add(history("Q-" + i, "user", "[{\"role\":\"user\",\"content\":\"问" + i + "\"}]"));
        }
        when(chatMessageHistoryDao.selectRecentByConversationIdDesc(eq("C001"), eq("Q-current"), eq(10)))
                .thenReturn(rows);

        JSONArray prefix = conversationSessionContextService.buildUserChatsPrefix(webhookVo);

        Assertions.assertEquals(10, prefix.size());
        Assertions.assertEquals("问1", prefix.getJSONObject(0).getString("content"));
        Assertions.assertEquals("问10", prefix.getJSONObject(9).getString("content"));
    }

    @Test
    void buildUserChatsPrefix_shouldReturnEmptyWhenDaoFails() {
        WebhookVo webhookVo = webhookWithMsgInput("{\"appendSessionContentType\":1}");
        webhookVo.setConversationId("C001");
        when(chatMessageHistoryDao.selectRecentByConversationIdDesc(eq("C001"), eq(null), eq(10)))
                .thenThrow(new RuntimeException("db down"));

        JSONArray prefix = conversationSessionContextService.buildUserChatsPrefix(webhookVo);

        Assertions.assertTrue(prefix.isEmpty());
    }

    private static WebhookVo webhookWithMsgInput(String msgInput) {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setMsgInput(msgInput);
        Messages messages = new Messages();
        messages.setTitle("当前问题");
        webhookVo.setMessages(messages);
        return webhookVo;
    }

    private static ChatMessageHistory history(String questionId, String lastMessageType, String content) {
        ChatMessageHistory history = new ChatMessageHistory();
        history.setQuestionId(questionId);
        history.setLastMessageType(lastMessageType);
        history.setContent(content);
        return history;
    }
}
