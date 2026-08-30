package com.nxin.chatbot.llm.service.channel;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanKnowledgeService;
import com.nxin.chatbot.llm.openclaw.service.OpenClawGatewayService;
import com.nxin.chatbot.llm.support.ChannelReplyTimingSupport;
import com.nxin.chatbot.llm.openclaw.service.OpenClawGatewayUserIdResolver;
import com.nxin.chatbot.llm.openclaw.service.OpenClawPendingQueueService;
import com.nxin.chatbot.llm.openclaw.service.OpenClawService;
import com.nxin.chatbot.llm.openclaw.service.OpenClawSkillDeployService;
import com.nxin.chatbot.llm.openclaw.service.UserOpenClawBindingService;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawGatewayStatusResponse;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.service.SsePushService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * §5.1：技能下发 CHAT_MESSAGE 仅在 pot 已就绪、streamChat 之前触发。
 */
@ExtendWith(MockitoExtension.class)
class OpenClawChannelSkillDeployTriggerTest {

    @Mock
    private OpenClawService openClawService;
    @Mock
    private OpenClawGatewayService openClawGatewayService;
    @Mock
    private UserOpenClawBindingService userOpenClawBindingService;
    @Mock
    private OpenClawGatewayUserIdResolver gatewayUserIdResolver;
    @Mock
    private OpenClawPendingQueueService openClawPendingQueueService;
    @Mock
    private OpenClawSkillDeployService openClawSkillDeployService;
    @Mock
    private DigitalHumanKnowledgeService digitalHumanKnowledgeService;
    @Mock
    private ChannelReplyTimingSupport channelReplyTimingSupport;
    @Mock
    private SsePushService ssePushService;

    @InjectMocks
    private OpenClawChannel openClawChannel;

    private WebhookVo webhookVo;
    private DigitalHuman digitalHuman;
    private BotChannel botChannel;

    @BeforeEach
    void setUp() {
        webhookVo = new WebhookVo();
        webhookVo.setBoId("70001");
        webhookVo.setGroupId("100");
        webhookVo.setSystemId("164");
        webhookVo.setConversationId("conv-1");
        webhookVo.setQuestionId("q1");
        digitalHuman = new DigitalHuman();
        digitalHuman.setId(88L);
        botChannel = new BotChannel();
        botChannel.setHost("http://fallback-host");
        botChannel.setAppKey("fallback-key");
        when(gatewayUserIdResolver.resolveGatewayUserId("164", "70001")).thenReturn("164#70001");
        lenient().when(digitalHumanKnowledgeService.mergeBoundZskIntoMsgInputString(
                any(DigitalHuman.class), nullable(Long.class), nullable(String.class)))
            .thenAnswer(invocation -> invocation.getArgument(2));
    }

    @Test
    void webhookChatChannel_whenReady_triggersChatMessageBeforeStreamChat() {
        when(openClawGatewayService.isGatewayEnabled()).thenReturn(true);
        OpenClawGatewayStatusResponse status = readyStatus();
        when(openClawGatewayService.queryStatus("164#70001")).thenReturn(status);

        openClawChannel.webhookChatChannel(webhookVo, digitalHuman, botChannel);

        verify(userOpenClawBindingService).saveOrUpdate(eq(164), eq(70001L), eq(status));
        verify(openClawSkillDeployService).syncForUserAsync(
            eq(164), eq(70001L), eq(100L), isNull(), isNull(), eq("conv-1"),
            eq(OpenClawSkillDeployService.SyncTrigger.CHAT_MESSAGE), eq(88L));
        verify(openClawService).streamChat(
            eq(openClawChannel), eq(webhookVo), eq(digitalHuman), eq(botChannel),
            eq("https://pod.example/v1"), eq("pod-key"), eq("164#70001"));
        verify(openClawPendingQueueService, never()).enqueue(any(), any(), any(), any(), any());
    }

    @Test
    void webhookChatChannel_whenNotReady_enqueuesPendingWithoutSkillDeploy() {
        when(openClawGatewayService.isGatewayEnabled()).thenReturn(true);
        OpenClawGatewayStatusResponse status = new OpenClawGatewayStatusResponse();
        status.setK8sState(1);
        when(openClawGatewayService.queryStatus("164#70001")).thenReturn(status);

        openClawChannel.webhookChatChannel(webhookVo, digitalHuman, botChannel);

        verify(openClawPendingQueueService).enqueue(
            eq("164#70001"), eq("164#70001"), eq(webhookVo), eq(digitalHuman), eq(botChannel));
        verify(openClawSkillDeployService, never()).syncForUserAsync(
            any(), any(), any(), any(), any(), any(), any(), any());
        verify(openClawService, never()).streamChat(
            any(), any(), any(), any(), any(), any(), any());
        verify(userOpenClawBindingService, never()).saveOrUpdate(any(), any(), any());
    }

    @Test
    void webhookChatChannel_whenGatewayDisabled_doesNotTriggerSkillDeploy() {
        when(openClawGatewayService.isGatewayEnabled()).thenReturn(false);

        openClawChannel.webhookChatChannel(webhookVo, digitalHuman, botChannel);

        verify(openClawSkillDeployService, never()).syncForUserAsync(
            any(), any(), any(), any(), any(), any(), any(), any());
        verify(openClawService).streamChat(
            eq(openClawChannel), eq(webhookVo), eq(digitalHuman), eq(botChannel),
            eq("http://fallback-host"), eq("fallback-key"), eq("164#70001"));
    }

    @Test
    void webhookChatChannel_whenQueryStatusFails_doesNotTriggerSkillDeploy() {
        when(openClawGatewayService.isGatewayEnabled()).thenReturn(true);
        when(openClawGatewayService.queryStatus("164#70001")).thenReturn(null);

        openClawChannel.webhookChatChannel(webhookVo, digitalHuman, botChannel);

        verify(openClawSkillDeployService, never()).syncForUserAsync(
            any(), any(), any(), any(), any(), any(), any(), any());
        verify(openClawService).streamChat(
            eq(openClawChannel), eq(webhookVo), eq(digitalHuman), eq(botChannel),
            eq("http://fallback-host"), eq("fallback-key"), eq("164#70001"));
    }

    private static OpenClawGatewayStatusResponse readyStatus() {
        OpenClawGatewayStatusResponse status = new OpenClawGatewayStatusResponse();
        status.setK8sState(2);
        status.setBaseUrl("https://pod.example/v1");
        status.setApiKey("pod-key");
        return status;
    }
}
