package com.fip.chatbot.schedule.service.handler;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.fip.chatbot.common.utils.StringUtils;
import com.fip.chatbot.conversation.domain.ChatMessageConversation;
import com.fip.chatbot.conversation.domain.ChatMessageHistory;
import com.fip.chatbot.conversation.service.ChatMessageService;
import com.fip.chatbot.conversation.support.ConversationOrgAttrsSupport;
import com.fip.chatbot.digital.domain.function.FunctionDetail;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.digital.service.function.FunctionDetailService;
import com.fip.chatbot.llm.LLMChannelAndData;
import com.fip.chatbot.llm.LLMChannelFactory;
import com.fip.chatbot.llm.support.ReplyTimingEntryPoint;
import com.fip.chatbot.llm.support.ReplyTimingIngressSupport;
import com.fip.chatbot.llm.support.ResolvedChannelSupport;
import com.fip.chatbot.rasa.vo.Messages;
import com.fip.chatbot.rasa.vo.WebhookVo;
import com.fip.chatbot.schedule.config.ScheduleProperties;
import com.fip.chatbot.schedule.domain.ScheduleTaskDef;
import com.fip.chatbot.schedule.domain.ScheduleTaskInstance;
import com.fip.chatbot.schedule.domain.TaskExecutionResult;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionRequest;
import com.fip.chatbot.schedule.domain.StructuredAgentExecutionResult;
import com.fip.chatbot.schedule.exception.NonRetryableScheduleException;
import com.fip.chatbot.schedule.exception.RetryableScheduleException;
import com.fip.chatbot.schedule.service.ScheduleDatasetTokenService;
import com.fip.chatbot.schedule.service.ScheduledTaskRunLauncher;
import com.fip.chatbot.schedule.support.ScheduleSkillMsgInputSupport;
import com.fip.chatbot.schedule.support.ScheduleWebhookAssembler;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * 统一 Agent 通道处理器：
 * - 有 skill_id：按技能执行
 * - 无 skill_id：按数字人执行
 * <p>
 * 触发语义：调用 {@code LLMChannel.webhookChatChannel(...)} 返回即视为“任务触发成功”，
 * 不同步等待模型最终产出；最终消息与落库由既有异步链路处理。
 * </p>
 */
@Slf4j
@Component
public class AgentTaskHandler {

    @Resource
    private LLMChannelFactory llmChannelFactory;
    @Resource
    private FunctionDetailService functionDetailService;
    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private ScheduleProperties scheduleProperties;
    @Resource
    private ScheduleDatasetTokenService scheduleDatasetTokenService;
    @Resource
    private ReplyTimingIngressSupport replyTimingIngressSupport;
    @Resource
    private ScheduledTaskRunLauncher scheduledTaskRunLauncher;

    /** 面向新任务中心的结构化入口，最终完成由异步回复事件确认。 */
    public StructuredAgentExecutionResult executeStructured(StructuredAgentExecutionRequest request) {
        if (request != null && StringUtils.isNotBlank(request.getSkipReason())) {
            return StructuredAgentExecutionResult.builder().accepted(false)
                    .errorCode("SKIPPED").errorMessage(request.getSkipReason()).build();
        }
        if (request == null || StringUtils.isBlank(request.getTaskRunId())
                || StringUtils.isBlank(request.getTaskName())
                || StringUtils.isBlank(request.getAgentCode())) {
            return StructuredAgentExecutionResult.builder().accepted(false)
                    .taskRunId(request == null ? null : request.getTaskRunId())
                    .errorCode("INVALID_REQUEST").errorMessage("taskRunId、taskName、agentCode 不能为空").build();
        }
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setTaskName(request.getTaskName());
        def.setTaskDescMd(request.getGoal());
        def.setDigitalHumanCode(request.getAgentCode());
        def.setSkillId(request.getSkillId());
        def.setSystemId(1);
        def.setTaskType("STRUCTURED_TASK");
        def.setTenantId(request.getTenantId());
        ScheduleTaskInstance instance = new ScheduleTaskInstance();
        instance.setTaskDefId(0L);
        instance.setExecutorUserId(request.getExecutorUserId() == null ? 0L : request.getExecutorUserId());
        instance.setDigitalHumanCode(request.getAgentCode());
        instance.setSkillId(request.getSkillId());
        instance.setSystemId(1);
        instance.setPayloadJson(request.getInputJson());
        instance.setExecuteMode("AGENT");
        instance.setTaskSource("AGENTICORCHA_TASK_CENTER");
        instance.setTraceId("task-run-" + request.getTaskRunId());
        try {
            WebhookVo vo = ScheduleWebhookAssembler.buildForExecution(instance, def);
            vo.setTaskRunId(request.getTaskRunId());
            vo.setTaskTenantId(request.getTenantId());
            if (StringUtils.isNotBlank(request.getInputJson())) vo.setMsgInput(request.getInputJson());
            TaskExecutionResult result = executeWithWebhook(instance, def, vo);
            return StructuredAgentExecutionResult.builder().accepted(result.isSuccess())
                    .taskRunId(request.getTaskRunId()).conversationId(vo.getConversationId())
                    .questionId(vo.getQuestionId()).errorCode(result.getResultCode())
                    .errorMessage(result.getResultMessage()).build();
        } catch (RuntimeException ex) {
            log.error("structured task execution failed taskRunId={}", request.getTaskRunId(), ex);
            return StructuredAgentExecutionResult.builder().accepted(false).taskRunId(request.getTaskRunId())
                    .errorCode("EXECUTION_ERROR").errorMessage(ex.getMessage()).build();
        }
    }

    private TaskExecutionResult executeWithWebhook(ScheduleTaskInstance instance, ScheduleTaskDef def, WebhookVo vo) {
        TaskExecutionResult tokenResult = injectDatasetToken(instance, vo);
        if (tokenResult != null) return tokenResult;
        if (StringUtils.isNotBlank(instance.getSkillId())) {
            TaskExecutionResult invalid = prepareSkillMode(instance, vo);
            if (invalid != null) return invalid;
        } else {
            TaskExecutionResult invalid = prepareDigitalHumanMode(vo);
            if (invalid != null) return invalid;
        }
        String originalTitle = vo.getMessages() != null ? vo.getMessages().getTitle() : null;
        LLMChannelAndData data = llmChannelFactory.createLLMChannel(vo);
        if (StringUtils.isNotBlank(data.getText())) return TaskExecutionResult.builder().success(false)
                .resultCode("CHANNEL").resultMessage(data.getText()).build();
        if (originalTitle != null && vo.getMessages() != null) vo.getMessages().setTitle(originalTitle);
        ensureConversationAndQuestion(vo, data.getDigitalHuman(), def.getTaskName());
        vo.setTimingEntryPoint(ReplyTimingEntryPoint.SCHEDULE);
        replyTimingIngressSupport.markRequestIngress(vo);
        replyTimingIngressSupport.markChannelStart(vo, data.getBotChannel(), data.getChannel().getClass().getSimpleName());
        data.getChannel().webhookChatChannel(vo, data.getDigitalHuman(), data.getBotChannel());
        return TaskExecutionResult.builder().success(true).resultCode("ACCEPTED").resultMessage("triggered")
                .resultConversationId(vo.getConversationId()).build();
    }

    public TaskExecutionResult execute(ScheduleTaskInstance instance, ScheduleTaskDef def) {
        StructuredAgentExecutionRequest structuredRequest = resolveScheduledTask(instance, def);
        if (structuredRequest != null) {
            StructuredAgentExecutionResult result = executeStructured(structuredRequest);
            return TaskExecutionResult.builder().success(result.isAccepted())
                    .resultCode(result.isAccepted() ? "ACCEPTED" : result.getErrorCode())
                    .resultMessage(result.isAccepted() ? "triggered" : result.getErrorMessage())
                    .resultConversationId(result.getConversationId()).build();
        }
        WebhookVo vo = ScheduleWebhookAssembler.buildForExecution(instance, def);
        TaskExecutionResult tokenResult = injectDatasetToken(instance, vo);
        if (tokenResult != null) {
            abortEarlyFailure(vo, "dataset-token-fail");
            return tokenResult;
        }
        if (StringUtils.isNotBlank(instance.getSkillId())) {
            TaskExecutionResult invalid = prepareSkillMode(instance, vo);
            if (invalid != null) {
                abortEarlyFailure(vo, "skill-invalid");
                return invalid;
            }
        } else {
            TaskExecutionResult invalid = prepareDigitalHumanMode(vo);
            if (invalid != null) {
                abortEarlyFailure(vo, "digital-human-invalid");
                return invalid;
            }
        }

        // 先保存原始标题（def.getTaskName()），createLLMChannel 内部可能通过 extendedFunctionPrompts 追加 prompt 内容修改 title，
        // 该修改用于 LLM 通道上下文增强，但不应污染会话历史中的问题内容字段
        String originalTitle = vo.getMessages() != null ? vo.getMessages().getTitle() : null;

        LLMChannelAndData data = llmChannelFactory.createLLMChannel(vo);
        if (StringUtils.isNotBlank(data.getText())) {
            vo.setTimingEntryPoint(ReplyTimingEntryPoint.SCHEDULE);
            replyTimingIngressSupport.recordAbort(vo, "channel-null");
            return TaskExecutionResult.builder().success(false).resultCode("CHANNEL").resultMessage(data.getText()).build();
        }
        String day = new SimpleDateFormat("yyyyMMdd").format(new Date());
        String conversationName = def.getTaskName() + "-" + day;
        // 恢复原始标题，确保 ensureConversationAndQuestion 写入会话历史的问题内容为纯 taskName
        if (originalTitle != null && vo.getMessages() != null) {
            vo.getMessages().setTitle(originalTitle);
        }
        ensureConversationAndQuestion(vo, data.getDigitalHuman(), conversationName);
        vo.setTimingEntryPoint(ReplyTimingEntryPoint.SCHEDULE);
        replyTimingIngressSupport.markRequestIngress(vo);
        replyTimingIngressSupport.markChannelStart(vo, data.getBotChannel(),
                data.getChannel().getClass().getSimpleName());
        data.getChannel().webhookChatChannel(vo, data.getDigitalHuman(), data.getBotChannel());
        return TaskExecutionResult.builder()
                .success(true)
                .resultCode("OK")
                .resultMessage("triggered")
                .resultConversationId(vo.getConversationId())
                .build();
    }

    private StructuredAgentExecutionRequest resolveScheduledTask(ScheduleTaskInstance instance, ScheduleTaskDef def) {
        if (instance == null || StringUtils.isBlank(instance.getPayloadJson())) return null;
        try {
            JSONObject payload = JSONObject.parseObject(instance.getPayloadJson());
            String taskDefinitionId = payload.getString("agenticorchaTaskDefinitionId");
            if (StringUtils.isBlank(taskDefinitionId)) return null;
            return scheduledTaskRunLauncher.launch(taskDefinitionId, "SCHEDULED", instance, def);
        } catch (RuntimeException ex) {
            log.warn("invalid AgenticOrcha schedule payload instanceId={}", instance.getId(), ex);
            return null;
        }
    }

    private void abortEarlyFailure(WebhookVo vo, String reason) {
        if (vo == null || StringUtils.isBlank(vo.getQuestionId())) {
            return;
        }
        vo.setTimingEntryPoint(ReplyTimingEntryPoint.SCHEDULE);
        replyTimingIngressSupport.recordAbort(vo, reason);
    }

    private TaskExecutionResult injectDatasetToken(ScheduleTaskInstance instance, WebhookVo vo) {
        try {
            String token = scheduleDatasetTokenService.resolveForInstance(instance);
            if (token == null) {
                if (StringUtils.isNotBlank(instance.getSkillId())) {
                    return TaskExecutionResult.builder()
                            .success(false)
                            .resultCode("TOKEN_FAIL")
                            .resultMessage("datasetToken 未注入：请开启 chatbot.schedule.dataset-token.enabled 并配置 STS")
                            .build();
                }
                return null;
            }
            JSONObject msg = StringUtils.isBlank(vo.getMsgInput()) ? new JSONObject() : JSONObject.parseObject(vo.getMsgInput());
            msg.put("datasetToken", token);
            vo.setMsgInput(msg.toJSONString());
            return null;
        } catch (RetryableScheduleException ex) {
            throw ex;
        } catch (NonRetryableScheduleException ex) {
            return TaskExecutionResult.builder()
                    .success(false)
                    .resultCode("TOKEN_FAIL")
                    .resultMessage(ex.getMessage())
                    .build();
        }
    }

    private TaskExecutionResult prepareSkillMode(ScheduleTaskInstance instance, WebhookVo vo) {
        FunctionDetail detail = functionDetailService.selectByCode(instance.getSkillId());
        if (detail == null) {
            return TaskExecutionResult.builder().success(false).resultCode("SKILL_NOT_FOUND")
                    .resultMessage("技能不存在: " + instance.getSkillId()).build();
        }
        JSONObject msg = StringUtils.isBlank(vo.getMsgInput()) ? new JSONObject() : JSONObject.parseObject(vo.getMsgInput());
        ScheduleSkillMsgInputSupport.applySkillToMsgInput(msg, detail);
        vo.setMsgInput(msg.toJSONString());
        return null;
    }

    private TaskExecutionResult prepareDigitalHumanMode(WebhookVo vo) {
        if (StringUtils.isBlank(vo.getCode())) {
            if (StringUtils.isNotBlank(scheduleProperties.getDefaultDigitalHumanCode())) {
                vo.setCode(scheduleProperties.getDefaultDigitalHumanCode());
            } else {
                return TaskExecutionResult.builder().success(false).resultCode("DH_CODE_EMPTY")
                        .resultMessage("数字人编码为空，请在任务或配置中指定").build();
            }
        }
        if (StringUtils.isBlank(vo.getMsgInput())) {
            JSONObject m = new JSONObject();
            m.put("query", "定时任务执行");
            vo.setMsgInput(m.toJSONString());
        }
        return null;
    }

    private void ensureConversationAndQuestion(WebhookVo vo, DigitalHuman digitalHuman, String name) {
        if (vo == null || digitalHuman == null || StringUtils.isBlank(vo.getConversationId()) || StringUtils.isBlank(vo.getQuestionId())) {
            return;
        }
        log.info("任务创建会话前：vo-title--3={}", vo.getMessages().getTitle());
        long time = System.currentTimeMillis();
        String systemId = StringUtils.isBlank(vo.getSystemId()) ? "1" : vo.getSystemId();

        ChatMessageConversation con = ChatMessageConversation.getConversation(vo, systemId, digitalHuman, time, name);
        con.setConversationType(2);
        chatMessageService.saveConversation(con);
        ChatMessageHistory question = new ChatMessageHistory();
        int position = chatMessageService.getConversationQuestionCount(vo.getConversationId());
        question.setUserId(Long.parseLong(vo.getBoId()));
        question.setHumanCode(vo.getCode());
        question.setRoleType(ResolvedChannelSupport.resolveHistoryRoleType(vo, digitalHuman.getRoleType()));
        question.setQuestionId(vo.getQuestionId());
        question.setConversationId(vo.getConversationId());
        question.setPosition(position);
        question.setSystemId(Integer.parseInt(systemId));
        question.setCreateTime(new Date(time));
        question.setUpdateTime(new Date(time));
        question.setStatus(true);
        ConversationOrgAttrsSupport.applyFromWebhook(question, vo);
        question.setParams(JSONObject.toJSONString(vo));
        question.setHasHumanResponse(false);
        question.setIsRead(true);
        question.setMessageCount(1);
        question.setLastMessageType("user");

        JSONObject contentItem = new JSONObject();
        contentItem.put("userId", vo.getBoId());
        contentItem.put("role", "user");
        contentItem.put("type", "text");
        contentItem.put("content", vo.getMessages() == null ? "定时任务执行" : vo.getMessages().getTitle());
        if (StringUtils.isNotBlank(vo.getMsgInput())) {
            try {
                contentItem.putAll(JSONObject.parseObject(vo.getMsgInput()));
            } catch (RuntimeException ignored) {
                // ignore non-json msgInput, keep base user content
            }
        }
        JSONArray content = new JSONArray(1);
        content.add(contentItem);
        question.setContent(content.toJSONString());
        chatMessageService.saveChatMessageHistory(question);
    }
}
