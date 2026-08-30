package com.nxin.chatbot.conversation.openim;

import com.nxin.chatbot.common.properties.IMHookProperties;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OpenImDeliverySupportTest {

    @Mock
    private IMHookProperties imHookProperties;

    @InjectMocks
    private OpenImDeliverySupport openImDeliverySupport;

    private WebhookVo webhookVo;

    @BeforeEach
    void setUp() {
        webhookVo = new WebhookVo();
        webhookVo.setBoId("1673225");
        webhookVo.setQuestionId("q1");
        webhookVo.setMessageRound("round1");
        webhookVo.setMsgInput("{\"openIm\":{\"appId\":4,\"bizType\":\"consult_group_ai\",\"bizId\":\"C-006\",\"target\":{\"kind\":\"im_group\",\"id\":\"4_g1\"}}}");
    }

    @Test
    void buildCommand_whenOpenImPresent_forwardsMinimalCommandWithoutSender() {
        Optional<ImDeliveryCommand> cmd = openImDeliverySupport.buildReplyCommand(webhookVo, "回复正文");

        assertTrue(cmd.isPresent());
        assertEquals("consult_group_ai", cmd.get().getBizType());
        assertEquals("im_group", cmd.get().getTarget().getKind());
        assertEquals("4_g1", cmd.get().getTarget().getId());
        assertNull(cmd.get().getSender());
        assertEquals("回复正文", cmd.get().getPayload().getText());
        assertEquals("1673225", cmd.get().getRequestContext().getBoId());
    }

    @Test
    void buildCommand_publicAccountAi_keepsTargetFromOpenImAndBoIdInContext() {
        webhookVo.setMsgInput("{\"openIm\":{\"appId\":4,\"bizType\":\"public_account_ai\",\"bizId\":\"acc001\","
                + "\"target\":{\"kind\":\"im_single\",\"id\":\"4_600001\"}}}");

        Optional<ImDeliveryCommand> cmd = openImDeliverySupport.buildReplyCommand(webhookVo, "公众号回复");

        assertTrue(cmd.isPresent());
        assertEquals("im_single", cmd.get().getTarget().getKind());
        assertEquals("4_600001", cmd.get().getTarget().getId());
        assertEquals("1673225", cmd.get().getRequestContext().getBoId());
        assertNull(cmd.get().getSender());
    }

    @Test
    void deliverReplyIfPresent_sendsCommandToImHook() {
        openImDeliverySupport.deliverReplyIfPresent(webhookVo, "你好，群消息测试");

        ArgumentCaptor<ImDeliveryCommand> captor = ArgumentCaptor.forClass(ImDeliveryCommand.class);
        verify(imHookProperties).sendImDeliveryCommand(captor.capture());
        ImDeliveryCommand sent = captor.getValue();
        assertEquals("consult_group_ai", sent.getBizType());
        assertEquals("C-006", sent.getBizId());
        assertEquals("4_g1", sent.getTarget().getId());
        assertEquals("你好，群消息测试", sent.getPayload().getText());
        assertEquals("q1", sent.getPayload().getQuestionId());
        assertEquals(Integer.valueOf(2002), sent.getPayload().getCustomType());
    }

    @Test
    void deliverReplyIfPresent_whenReplyBlank_doesNotSend() {
        openImDeliverySupport.deliverReplyIfPresent(webhookVo, "  ");

        verify(imHookProperties, never()).sendImDeliveryCommand(any());
    }
}
