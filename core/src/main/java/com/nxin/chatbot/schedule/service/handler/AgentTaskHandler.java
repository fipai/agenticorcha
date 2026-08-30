package com.nxin.chatbot.schedule.service.handler;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.conversation.support.ConversationOrgAttrsSupport;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.llm.LLMChannelAndData;
import com.nxin.chatbot.llm.LLMChannelFactory;
import com.nxin.chatbot.llm.support.ReplyTimingEntryPoint;
import com.nxin.chatbot.llm.support.ReplyTimingIngressSupport;
import com.nxin.chatbot.llm.support.ResolvedChannelSupport;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.schedule.config.ScheduleProperties;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.domain.TaskExecutionResult;
import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;
import com.nxin.chatbot.schedule.exception.RetryableScheduleException;
import com.nxin.chatbot.schedule.service.ScheduleDatasetTokenService;
import com.nxin.chatbot.schedule.support.ScheduleSkillMsgInputSupport;
import com.nxin.chatbot.schedule.support.ScheduleWebhookAssembler;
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

    public TaskExecutionResult execute(ScheduleTaskInstance instance, ScheduleTaskDef def) {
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
