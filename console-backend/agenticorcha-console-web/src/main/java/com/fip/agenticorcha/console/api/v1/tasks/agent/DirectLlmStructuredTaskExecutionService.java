package com.fip.agenticorcha.console.api.v1.tasks.agent;

import com.fip.agenticorcha.console.integration.fip.DirectLlmAgentException;
import com.fip.agenticorcha.console.integration.fip.DirectLlmChatClient;
import com.fip.agenticorcha.console.integration.fip.DirectLlmChatRequest;
import com.fip.agenticorcha.console.integration.fip.DirectLlmReply;
import com.fip.agenticorcha.console.integration.fip.FipTokenUsageClient;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionResult;
import com.fip.chatbot.schedule.event.StructuredTaskReplyEvent;
import com.fip.chatbot.schedule.service.StructuredTaskExecutionService;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 任务中心的 agent 执行器 —— 直接走已经跑着的 {@code orcha-direct-llm}。
 *
 * <p><b>为什么是这一条路</b>：控制台进程里没有 {@code com.fip.chatbot.*} 的 bean，
 * 旧 agent 执行器（{@code StructuredTaskExecutionServiceImpl}）从来没被扫到，
 * 于是每次 run 都落 {@code FAILED/EXECUTION_UNAVAILABLE} —— 生产上**一条成功的 run 都没有过**。
 * 把整张 {@code com.fip.chatbot} 依赖图拖进 console-web 不是一行能解决的，
 * 所以这里在本模块内实现同一个接口，直接调同机的 direct-llm（FastAPI，7998）。
 *
 * <p><b>时序</b>：{@code TaskService.startRun} 在**事务里**调用 {@code execute}，
 * 此刻 run 行还没提交。所以真正调用模型的动作挂在 {@code afterCommit} 上 ——
 * 保证模型开始跑的时候 run 行已经在库里、别的线程看得见。
 *
 * <p><b>为什么事件必须在自建线程上发</b>：Spring 的 {@code afterCompletion} 早于
 * {@code cleanupAfterCompletion} 执行，后者才解绑 DataSource 资源 ——
 * 在 {@code afterCompletion} 里发事件，监听器上的 {@code @Transactional}
 * 会**加入那个已经提交完的事务**，写出去的东西不会正常提交。
 * 所以只有 {@code afterCommit} + 自有线程这一种组合是干净的。
 */
@Slf4j
@Component
public class DirectLlmStructuredTaskExecutionService implements StructuredTaskExecutionService {

    /** 执行开关关着时的错误码 —— 如实说「没打开」，不说「执行器不存在」。 */
    public static final String ERROR_CODE_DISABLED = "AGENT_EXECUTION_DISABLED";
    /** 队列满了、这次执行根本没被接收。 */
    public static final String ERROR_CODE_REJECTED = "AGENT_EXECUTION_REJECTED";
    /** 非预期异常。 */
    public static final String ERROR_CODE_EXECUTION_ERROR = "AGENT_EXECUTION_ERROR";

    private final DirectLlmChatClient client;
    private final ApplicationEventPublisher publisher;
    private final AgentExecutionProperties properties;
    private final FipTokenUsageClient usageClient;
    private final ThreadPoolExecutor executor;
    private final ExecutorService failurePublisher;

    public DirectLlmStructuredTaskExecutionService(DirectLlmChatClient client,
                                                   ApplicationEventPublisher publisher,
                                                   AgentExecutionProperties properties,
                                                   FipTokenUsageClient usageClient) {
        this.client = client;
        this.publisher = publisher;
        this.properties = properties;
        this.usageClient = usageClient;
        int threads = Math.max(1, properties.getWorkerThreads());
        int capacity = Math.max(1, properties.getQueueCapacity());
        this.executor = new ThreadPoolExecutor(threads, threads, 60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(capacity),
                daemonFactory("agent-exec-"),
                new ThreadPoolExecutor.AbortPolicy());
        this.failurePublisher = Executors.newSingleThreadExecutor(daemonFactory("agent-exec-fail-"));
    }

    @Override
    public StructuredAgentExecutionResult execute(StructuredAgentExecutionRequest request) {
        // 顺序与 core 侧 AgentTaskHandler.executeStructured 一致：skipReason 最先判。
        if (request != null && isNotBlank(request.getSkipReason())) {
            return StructuredAgentExecutionResult.builder().accepted(false)
                    .errorCode("SKIPPED").errorMessage(request.getSkipReason()).build();
        }
        if (request == null || isBlank(request.getTaskRunId())
                || isBlank(request.getTaskName()) || isBlank(request.getAgentCode())) {
            return StructuredAgentExecutionResult.builder().accepted(false)
                    .taskRunId(request == null ? null : request.getTaskRunId())
                    .errorCode("INVALID_REQUEST").errorMessage("taskRunId、taskName、agentCode 不能为空").build();
        }
        if (!properties.isEnabled()) {
            return StructuredAgentExecutionResult.builder().accepted(false)
                    .taskRunId(request.getTaskRunId())
                    .errorCode(ERROR_CODE_DISABLED)
                    .errorMessage("任务中心的 agent 执行开关未打开（agenticorcha.agent.enabled=false）").build();
        }
        schedule(request);
        return StructuredAgentExecutionResult.builder().accepted(true).taskRunId(request.getTaskRunId()).build();
    }

    /**
     * 把真正的调用挂到事务提交之后。
     *
     * <p>没有事务在跑时（比如被单元测试直接调用）就直接执行，并留下 WARN ——
     * 那种场景下 run 行可能还没提交，但那是调用方的问题，不是这里的。
     */
    private void schedule(StructuredAgentExecutionRequest request) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            log.warn("no active transaction, running agent execution immediately taskRunId={}", request.getTaskRunId());
            submit(request);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                submit(request);
            }
        });
    }

    private void submit(StructuredAgentExecutionRequest request) {
        try {
            executor.execute(() -> runAgent(request));
        } catch (RejectedExecutionException ex) {
            log.error("agent execution queue is full, taskRunId={}", request.getTaskRunId());
            // 失败事件也得在自己的线程上发 —— 在当前线程发会踩到事务上下文的坑。
            failurePublisher.execute(() -> publisher.publishEvent(new AgentExecutionFailureEvent(
                    request.getTaskRunId(), request.getTenantId(), ERROR_CODE_REJECTED,
                    "agent 执行队列已满，本次执行未被接收")));
        }
    }

    private void runAgent(StructuredAgentExecutionRequest request) {
        String runId = request.getTaskRunId();
        try {
            DirectLlmReply reply = client.chat(buildChatRequest(request));
            // 用量上报在发事件之前，且与 run 的结局无关：模型真跑过了，消耗就发生了 ——
            // 哪怕这条 run 已被取消、回复会被监听器丢掉，那笔 token 也得记上。
            usageClient.report(reply.conversationId(), request.getTenantId(),
                    request.getAgentCode(), reply.tokenTotal());
            // historyContent 传 null：LLM 的回复正文可能是一段 JSON，里面带 "url" 字段，
            // 会被 TaskReplyEventListener 当成文件产出物 —— 那是凭空多出一个 DATASET。
            publisher.publishEvent(new StructuredTaskReplyEvent(
                    runId,
                    request.getTenantId(),
                    reply.conversationId(),
                    reply.questionId(),
                    reply.reply(),
                    reply.contentType(),
                    null,
                    Map.of("tokenTotal", reply.tokenTotal())));
        } catch (DirectLlmAgentException ex) {
            publishFailure(runId, request.getTenantId(), ex.getErrorCode(), ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("agent execution error taskRunId={}", runId, ex);
            publishFailure(runId, request.getTenantId(), ERROR_CODE_EXECUTION_ERROR, ex.getMessage());
        }
    }

    private void publishFailure(String runId, String tenantId, String errorCode, String errorMessage) {
        try {
            publisher.publishEvent(new AgentExecutionFailureEvent(runId, tenantId, errorCode, errorMessage));
        } catch (RuntimeException ex) {
            log.error("failed to publish agent failure event taskRunId={} errorCode={}", runId, errorCode, ex);
        }
    }

    private DirectLlmChatRequest buildChatRequest(StructuredAgentExecutionRequest request) {
        String conversationId = UUID.randomUUID().toString();
        // question_id 是 feedback_id 的最后一段 —— 带上 "#" 才切得出非空的 question_id。
        String feedbackId = conversationId + "#" + UUID.randomUUID();
        return new DirectLlmChatRequest(
                conversationId,
                feedbackId,
                request.getAgentCode(),
                buildRoleSettings(request.getTaskName()),
                properties.getLlmName(),
                properties.getTemperature(),
                buildUserContent(request),
                0, 0, 0);
    }

    private String buildRoleSettings(String taskName) {
        String base = properties.getRoleSettings();
        return (base == null ? "" : base) + " 当前执行的任务是「" + taskName + "」。";
    }

    private String buildUserContent(StructuredAgentExecutionRequest request) {
        StringBuilder content = new StringBuilder();
        content.append("任务目标：").append(isBlank(request.getGoal()) ? request.getTaskName() : request.getGoal());
        if (isNotBlank(request.getInputJson())) {
            content.append("\n\n输入参数：").append(request.getInputJson());
        }
        int limit = Math.max(1, properties.getMaxInputChars());
        String text = content.toString();
        return text.length() <= limit ? text : text.substring(0, limit);
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
        failurePublisher.shutdown();
    }

    private static ThreadFactory daemonFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean isNotBlank(String value) {
        return !isBlank(value);
    }
}
