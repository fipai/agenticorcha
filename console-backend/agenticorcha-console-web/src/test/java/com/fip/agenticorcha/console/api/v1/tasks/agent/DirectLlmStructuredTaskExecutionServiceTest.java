package com.fip.agenticorcha.console.api.v1.tasks.agent;

import com.fip.agenticorcha.console.integration.fip.DirectLlmAgentException;
import com.fip.agenticorcha.console.integration.fip.DirectLlmChatClient;
import com.fip.agenticorcha.console.integration.fip.DirectLlmChatRequest;
import com.fip.agenticorcha.console.integration.fip.DirectLlmReply;
import com.fip.agenticorcha.console.integration.fip.FipTokenUsageClient;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionResult;
import com.fip.chatbot.schedule.event.StructuredTaskReplyEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 任务中心 agent 执行器的行为契约。
 *
 * <p>三件事被钉死：
 * ① 开关关着时<b>如实说「开关没开」</b>，而不是沿用旧代码那句「执行器不存在」；
 * ② {@code skipReason} 的优先级最高（与 core 侧 {@code AgentTaskHandler.executeStructured} 一致）；
 * ③ 成功与失败走<b>两条不同的通道</b> —— 失败绝不能复用 {@code StructuredTaskReplyEvent}，
 * 否则 {@code TaskReplyEventListener} 会把失败标成 SUCCEEDED。
 */
class DirectLlmStructuredTaskExecutionServiceTest {

    private DirectLlmChatClient client;
    private RecordingPublisher publisher;
    private AgentExecutionProperties properties;
    private FipTokenUsageClient usageClient;
    private DirectLlmStructuredTaskExecutionService service;

    /** 记录发布出去的事件，并给测试一个「等事件到达」的抓手。 */
    private static final class RecordingPublisher implements ApplicationEventPublisher {
        final CopyOnWriteArrayList<Object> events = new CopyOnWriteArrayList<>();
        final CountDownLatch latch = new CountDownLatch(1);

        @Override
        public void publishEvent(Object event) {
            events.add(event);
            latch.countDown();
        }
    }

    @BeforeEach
    void setUp() {
        client = mock(DirectLlmChatClient.class);
        publisher = new RecordingPublisher();
        properties = new AgentExecutionProperties();
        properties.setEnabled(true);
        usageClient = mock(FipTokenUsageClient.class);
        service = new DirectLlmStructuredTaskExecutionService(client, publisher, properties, usageClient);
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    private static StructuredAgentExecutionRequest request() {
        return StructuredAgentExecutionRequest.builder()
                .taskRunId(UUID.randomUUID().toString())
                .tenantId("tenant-1")
                .taskName("销售日报")
                .goal("生成昨天的销售日报")
                .agentCode("sales-agent")
                .inputJson("{\"store\":\"A\"}")
                .build();
    }

    @Test
    void disabledSwitchReportsDisabledInsteadOfPretendingExecutorIsMissing() {
        properties.setEnabled(false);

        StructuredAgentExecutionResult result = service.execute(request());

        assertEquals(false, result.isAccepted());
        assertEquals(DirectLlmStructuredTaskExecutionService.ERROR_CODE_DISABLED, result.getErrorCode());
    }

    @Test
    void skipReasonIsCheckedBeforeEverythingElse() {
        StructuredAgentExecutionRequest req = StructuredAgentExecutionRequest.builder()
                .taskRunId(UUID.randomUUID().toString())
                .skipReason("上一条 run 还在等审批")
                .build();

        StructuredAgentExecutionResult result = service.execute(req);

        assertEquals(false, result.isAccepted());
        assertEquals("SKIPPED", result.getErrorCode());
        assertEquals("上一条 run 还在等审批", result.getErrorMessage());
    }

    @Test
    void blankRequiredFieldsAreRejected() {
        StructuredAgentExecutionRequest req = StructuredAgentExecutionRequest.builder()
                .taskRunId(UUID.randomUUID().toString())
                .taskName("日报")
                .build();

        StructuredAgentExecutionResult result = service.execute(req);

        assertEquals(false, result.isAccepted());
        assertEquals("INVALID_REQUEST", result.getErrorCode());
    }

    @Test
    void successfulRunPublishesReplyEventWithoutUrlKey() throws Exception {
        when(client.chat(any())).thenReturn(new DirectLlmReply(
                "conv-1", "q1", "今天销量 12 万", "text", Map.of("deepseek-chat", 268)));

        StructuredAgentExecutionResult result = service.execute(request());

        assertTrue(result.isAccepted());
        assertTrue(publisher.latch.await(5, TimeUnit.SECONDS));

        StructuredTaskReplyEvent event = publisher.events.stream()
                .filter(StructuredTaskReplyEvent.class::isInstance)
                .map(StructuredTaskReplyEvent.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("没有发布 StructuredTaskReplyEvent"));

        assertEquals("今天销量 12 万", event.getReply());
        assertEquals("conv-1", event.getConversationId());
        // historyContent 必须是 null：LLM 的回复正文可能是一段 JSON，里面带 "url" 字段，
        // 会被 TaskReplyEventListener 当成文件产出物 —— 那是凭空多出一个 DATASET。
        assertNull(event.getHistoryContent());
        assertNotNull(event.getExtraParams());
    }

    @Test
    void failedRunPublishesFailureEventNotReplyEvent() throws Exception {
        when(client.chat(any())).thenThrow(
                new DirectLlmAgentException("AGENT_LLM_MOCK_RESPONSE", "拿到的是 mock 旁路的应答"));

        service.execute(request());

        assertTrue(publisher.latch.await(5, TimeUnit.SECONDS));

        AgentExecutionFailureEvent failure = publisher.events.stream()
                .filter(AgentExecutionFailureEvent.class::isInstance)
                .map(AgentExecutionFailureEvent.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("没有发布 AgentExecutionFailureEvent"));

        assertEquals("AGENT_LLM_MOCK_RESPONSE", failure.errorCode());
        assertTrue(publisher.events.stream().noneMatch(StructuredTaskReplyEvent.class::isInstance),
                "失败绝不能走成功通道 —— 否则 run 会被标成 SUCCEEDED");
    }

    /**
     * 成功跑完必须把用量上报出去 —— 这条路以前完全不报，DashboardToken 的总量
     * 因此少算了任务中心这一块消耗。
     */
    @Test
    void successfulRunReportsTokenUsage() {
        when(client.chat(any())).thenReturn(new DirectLlmReply(
                "conv-1", "q1", "今天销量 12 万", "text", Map.of("deepseek-chat", 268)));

        service.execute(request());

        verify(usageClient, timeout(5000)).report(
                "conv-1", "tenant-1", "sales-agent", Map.of("deepseek-chat", 268));
    }

    /** 失败的那次没有模型调用，也就没有消耗 —— 不许凭空报一行。 */
    @Test
    void failedRunDoesNotReportUsage() throws Exception {
        when(client.chat(any())).thenThrow(
                new DirectLlmAgentException("AGENT_LLM_MOCK_RESPONSE", "拿到的是 mock 旁路的应答"));

        service.execute(request());

        assertTrue(publisher.latch.await(5, TimeUnit.SECONDS));
        verify(usageClient, never()).report(any(), any(), any(), any());
    }

    @Test
    void userContentCarriesGoalAndInputAndRespectsTruncationLimit() {
        properties.setMaxInputChars(20);
        properties.setRoleSettings("你是销售助手");
        when(client.chat(any())).thenReturn(
                new DirectLlmReply("c", "q", "ok", "text", Map.of("m", 1)));
        org.mockito.ArgumentCaptor<DirectLlmChatRequest> captor =
                org.mockito.ArgumentCaptor.forClass(DirectLlmChatRequest.class);

        service.execute(request());

        // 执行器在 daemon 线程上跑，chat 是异步发生的 —— 用 timeout 等它真的调过。
        verify(client, timeout(5000)).chat(captor.capture());
        DirectLlmChatRequest sent = captor.getValue();
        assertEquals("sales-agent", sent.roleName());
        assertTrue(sent.roleSettings().contains("你是销售助手"));
        assertTrue(sent.roleSettings().contains("销售日报"));
        assertEquals(20, sent.userContent().length());
    }
}
