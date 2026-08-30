package com.nxin.chatbot.llm.openclaw.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.conversation.dto.TokenUsageDetail;
import com.nxin.chatbot.engram.domain.EngramPrepareResult;
import com.nxin.chatbot.engram.service.EngramMemoryOrchestrator;
import com.nxin.chatbot.engram.support.EngramPromptInjector;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.conversation.service.TokenUsageRecorder;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanSkillsService;
import com.nxin.chatbot.knowledge.zsk.service.ZskKnowledgeRetrieveService;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.enums.SSEChannel;
import okhttp3.MediaType;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * OpenClaw 流式 SSE：mock usage 分片，验证 TokenUsageRecorder 与 model_name=openclaw。
 */
@ExtendWith(MockitoExtension.class)
class OpenClawServiceImplStreamTest {

    @Mock
    private ChatMessageService chatMessageService;
    @Mock
    private TokenUsageRecorder tokenUsageRecorder;
    @Mock
    private DigitalHumanSkillsService digitalHumanSkillsService;
    @Mock
    private EngramMemoryOrchestrator engramMemoryOrchestrator;
    @Mock
    private EngramPromptInjector engramPromptInjector;
    @Mock
    private ZskKnowledgeRetrieveService zskKnowledgeRetrieveService;
    @Mock
    private AbstractChannel channel;
    @Spy
    @InjectMocks
    private OpenClawServiceImpl openClawService;

    @BeforeEach
    void stubEngramAndZsk() {
        lenient().when(engramMemoryOrchestrator.prepareTurn(any(), isNull(), anyString()))
                .thenReturn(EngramPrepareResult.none());
        lenient().when(zskKnowledgeRetrieveService.buildInjectContext(anyString(), any()))
                .thenReturn("");
    }

    @Test
    void streamChat_recordsUsageFromResponseCompletedChunk() throws Exception {
        String sse = """
                data: {"choices":[{"delta":{"content":"hello"}}]}
                
                data: {"type":"response.completed","response":{"usage":{"input_tokens":100,"output_tokens":20,"total_tokens":120}}}
                
                data: [DONE]
                """;
        doReturn(buildMockSseResponse(sse)).when(openClawService)
                .executeRequest(anyString(), anyString(), any(JSONObject.class));
        doAnswer(inv -> null).when(channel).runNextStepWithZntBypass(
                any(), any(), any(), anyString(), any(), anyLong(), any(), any());

        WebhookVo webhookVo = baseWebhookVo();
        openClawService.streamChat(
                channel, webhookVo, new DigitalHuman(), baseBotChannel(),
                "http://127.0.0.1:9", "test-key", "164#70001");

        ArgumentCaptor<TokenUsageDetail> detailCaptor = ArgumentCaptor.forClass(TokenUsageDetail.class);
        verify(tokenUsageRecorder).recordRequestUsage(eq(webhookVo), detailCaptor.capture());
        TokenUsageDetail detail = detailCaptor.getValue();
        assertEquals("openclaw", detail.getModelName());
        assertEquals(100L, detail.getInputTokens());
        assertEquals(20L, detail.getOutputTokens());
        assertEquals(120L, detail.getTotalTokens());
        assertEquals("openclaw", detail.getChannelSource());
        assertEquals("conv-test-1", detail.getThreadId());

        ArgumentCaptor<JSONObject> extraCaptor = ArgumentCaptor.forClass(JSONObject.class);
        verify(chatMessageService).asyncUpdateReplyToChatMessageHistory(
                eq(webhookVo), eq("hello"), eq(ContentType.MARKDOWN.getCode()), isNull(), extraCaptor.capture());
        JSONObject usage = extraCaptor.getValue().getJSONObject("usage");
        assertNotNull(usage);
        assertEquals(120, usage.getIntValue("total_tokens"));
    }

    @Test
    void streamChat_tokenUsageEvent_overridesModelNameToOpenclawBoId() throws Exception {
        JSONObject innerPayload = new JSONObject();
        innerPayload.put("model", "deepseek-v4-flash");
        JSONObject request = new JSONObject();
        request.put("input_tokens", 10);
        request.put("output_tokens", 2);
        request.put("total_tokens", 12);
        innerPayload.put("request", request);
        JSONObject eventChunk = new JSONObject();
        eventChunk.put("event", "token_usage");
        eventChunk.put("payload", innerPayload.toJSONString());
        String sse = "data: " + eventChunk.toJSONString() + "\n\ndata: [DONE]\n";
        doReturn(buildMockSseResponse(sse)).when(openClawService)
                .executeRequest(anyString(), anyString(), any(JSONObject.class));
        doAnswer(inv -> null).when(channel).runNextStepWithZntBypass(
                any(), any(), any(), anyString(), any(), anyLong(), any(), any());

        WebhookVo webhookVo = baseWebhookVo();
        openClawService.streamChat(
                channel, webhookVo, new DigitalHuman(), baseBotChannel(),
                "http://127.0.0.1:9", "test-key", "164#70001");

        ArgumentCaptor<TokenUsageDetail> detailCaptor = ArgumentCaptor.forClass(TokenUsageDetail.class);
        verify(tokenUsageRecorder).recordRequestUsage(eq(webhookVo), detailCaptor.capture());
        assertEquals("openclaw", detailCaptor.getValue().getModelName());
        assertEquals(12L, detailCaptor.getValue().getTotalTokens());
    }

    @Test
    void streamChat_tokenUsageEvent_skipsDuplicateUsageFromCompletedChunk() throws Exception {
        JSONObject innerPayload = new JSONObject();
        JSONObject request = new JSONObject();
        request.put("input_tokens", 5);
        request.put("output_tokens", 1);
        request.put("total_tokens", 6);
        innerPayload.put("request", request);
        JSONObject eventChunk = new JSONObject();
        eventChunk.put("event", "token_usage");
        eventChunk.put("payload", innerPayload.toJSONString());
        JSONObject completedChunk = new JSONObject();
        JSONObject response = new JSONObject();
        JSONObject usageObj = new JSONObject();
        usageObj.put("input_tokens", 999);
        usageObj.put("output_tokens", 999);
        usageObj.put("total_tokens", 1998);
        response.put("usage", usageObj);
        completedChunk.put("response", response);
        String sse = "data: " + eventChunk.toJSONString() + "\n\n"
                + "data: " + completedChunk.toJSONString() + "\n\n"
                + "data: [DONE]\n";
        doReturn(buildMockSseResponse(sse)).when(openClawService)
                .executeRequest(anyString(), anyString(), any(JSONObject.class));
        doAnswer(inv -> null).when(channel).runNextStepWithZntBypass(
                any(), any(), any(), anyString(), any(), anyLong(), any(), any());

        WebhookVo webhookVo = baseWebhookVo();
        openClawService.streamChat(
                channel, webhookVo, new DigitalHuman(), baseBotChannel(),
                "http://127.0.0.1:9", "test-key", "164#70001");

        verify(tokenUsageRecorder).recordRequestUsage(any(), any());
        ArgumentCaptor<JSONObject> extraCaptor = ArgumentCaptor.forClass(JSONObject.class);
        verify(chatMessageService).asyncUpdateReplyToChatMessageHistory(
                any(), anyString(), anyString(), isNull(), extraCaptor.capture());
        assertEquals(6, extraCaptor.getValue().getJSONObject("usage").getIntValue("total_tokens"));
    }

    @Test
    void streamChat_injectsEngramBlockBeforeKnowledgeContext() throws Exception {
        JSONObject soul = new JSONObject();
        soul.put("narrative", "manager profile");
        JSONObject memory = new JSONObject();
        memory.put("injected_text", "likes conclusions first");
        when(engramMemoryOrchestrator.prepareTurn(any(), isNull(), anyString()))
                .thenReturn(EngramPrepareResult.of(soul, memory));
        when(engramPromptInjector.buildOpenClawSoulMemoryBlock(soul, memory))
                .thenReturn("【用户 Soul 与记忆（agent_data 语义，仅供模型遵循）】\n{\"user_soul\":{},\"user_memory\":{}}\n\n");
        when(zskKnowledgeRetrieveService.buildInjectContext(anyString(), any()))
                .thenReturn("【知识库上下文】zsk chunk");

        ArgumentCaptor<JSONObject> bodyCaptor = ArgumentCaptor.forClass(JSONObject.class);
        doReturn(buildMockSseResponse("data: [DONE]\n")).when(openClawService)
                .executeRequest(anyString(), anyString(), bodyCaptor.capture());
        doAnswer(inv -> null).when(channel).runNextStepWithZntBypass(
                any(), any(), any(), anyString(), any(), anyLong(), any(), any());

        openClawService.streamChat(
                channel, baseWebhookVo(), new DigitalHuman(), baseBotChannel(),
                "http://127.0.0.1:9", "test-key", "164#70001");

        String instructions = bodyCaptor.getValue().getString("instructions");
        assertNotNull(instructions);
        int soulIdx = instructions.indexOf("【用户 Soul 与记忆");
        int zskIdx = instructions.indexOf("【知识库上下文】");
        assertTrue(soulIdx >= 0);
        assertTrue(zskIdx > soulIdx, "soul/memory 应在知识库上下文之前");
    }

    @Test
    void resolveOpenClawModelName_returnsOpenclaw() {
        WebhookVo vo = new WebhookVo();
        vo.setBoId("999");
        assertEquals("openclaw", OpenClawServiceImpl.resolveOpenClawModelName(vo));
    }

    private static WebhookVo baseWebhookVo() {
        WebhookVo vo = new WebhookVo();
        vo.setBoId("1673225");
        vo.setQuestionId("q-openclaw-1");
        vo.setConversationId("conv-test-1");
        vo.setSseChannel(SSEChannel.CHAT_BOT.getId());
        Messages messages = new Messages();
        messages.setTitle("hi");
        vo.setMessages(messages);
        return vo;
    }

    private static BotChannel baseBotChannel() {
        BotChannel botChannel = new BotChannel();
        botChannel.setHost("http://127.0.0.1:9");
        botChannel.setPath("/v1/responses");
        botChannel.setModelName("openclaw");
        return botChannel;
    }

    private static Response buildMockSseResponse(String sseBody) {
        ResponseBody body = ResponseBody.create(sseBody, MediaType.parse("text/event-stream; charset=utf-8"));
        return new Response.Builder()
                .request(new Request.Builder().url("http://127.0.0.1:9/v1/responses").build())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body)
                .build();
    }
}
