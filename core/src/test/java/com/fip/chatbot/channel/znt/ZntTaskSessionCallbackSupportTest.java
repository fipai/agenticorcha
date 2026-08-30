package com.nxin.chatbot.channel.znt;

import com.nxin.chatbot.channel.znt.support.ZntTaskSessionCallbackSupport;
import com.nxin.chatbot.common.properties.ZntServiceProperties;
import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ZntTaskSessionCallbackSupportTest {

    @Mock
    private ZntServiceProperties zntServiceProperties;

    @Test
    void pushTaskSessionEndReply_sendsCallbackV2ForTaskConversation() {
        WebhookVo vo = new WebhookVo();
        vo.setConversationType(ConversationType.TASK.getCode());
        vo.setConversationId("conv-task-1");
        vo.setBoId("1787161");
        Messages messages = new Messages();
        messages.setTitle("日报任务");
        vo.setMessages(messages);

        DigitalHuman human = new DigitalHuman();
        human.setCode("dh-test");
        human.setAccountId(739L);
        human.setJid("jid-test");

        ZntTaskSessionCallbackSupport.pushTaskSessionEndReply(
                zntServiceProperties,
                vo,
                human,
                "**结果**\n\n任务已完成"
        );

        ArgumentCaptor<ReplyData> captor = ArgumentCaptor.forClass(ReplyData.class);
        verify(zntServiceProperties).sendChatCallbackV2(captor.capture());
        ReplyData sent = captor.getValue();
        assertEquals(CallbackType.REPLY.getCode(), sent.getType());
        assertEquals(1787161L, sent.getUserId());
        assertEquals("739", sent.getAccountId());
        assertEquals("conv-task-1", sent.getCustoms().getString("replyId"));
        assertEquals("**日报任务**\n\n**结果**\n\n任务已完成", sent.getText());
    }

    @Test
    void pushTaskSessionEndReply_skipsNonTaskConversation() {
        WebhookVo vo = new WebhookVo();
        vo.setConversationType(1);
        vo.setConversationId("conv-1");
        vo.setBoId("1");

        DigitalHuman human = new DigitalHuman();
        human.setCode("dh");
        human.setAccountId(1L);
        human.setJid("j");

        ZntTaskSessionCallbackSupport.pushTaskSessionEndReply(zntServiceProperties, vo, human, "hello");
        verify(zntServiceProperties, never()).sendChatCallbackV2(any());
    }

    @Test
    void pushTaskSessionEndReply_usesDefaultTaskTitleWhenMessagesMissing() {
        WebhookVo vo = new WebhookVo();
        vo.setConversationType(ConversationType.TASK.getCode());
        vo.setConversationId("conv-task-2");
        vo.setBoId("1787161");

        DigitalHuman human = new DigitalHuman();
        human.setCode("dh-test");
        human.setAccountId(739L);
        human.setJid("jid-test");

        ZntTaskSessionCallbackSupport.pushTaskSessionEndReply(
                zntServiceProperties,
                vo,
                human,
                "执行完成"
        );

        ArgumentCaptor<ReplyData> captor = ArgumentCaptor.forClass(ReplyData.class);
        verify(zntServiceProperties).sendChatCallbackV2(captor.capture());
        assertEquals("**任务通知**\n\n执行完成", captor.getValue().getText());
    }
}
