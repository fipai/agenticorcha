package com.nxin.chatbot.conversation.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.sensitiveWord.support.ModerationConfigResolver;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.common.utils.uuid.UUID;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.enums.MessageChannel;
import com.nxin.chatbot.conversation.service.AsyncModelReplyService;
import com.nxin.chatbot.conversation.service.ConversationChatChannelService;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.conversation.support.ConversationOrgAttrsSupport;
import com.nxin.chatbot.conversation.support.WebhookTraceSupport;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.LLMChannelAndData;
import com.nxin.chatbot.llm.LLMChannelFactory;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.service.ChatStageDetailService;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.llm.service.ModelDataService;
import com.nxin.chatbot.llm.support.ReplyTimingIngressSupport;
import com.nxin.chatbot.llm.support.ResolvedChannelSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.controller.SseEmitterServer;
import com.nxin.chatbot.usagequota.domain.vo.UsageQuotaCheckResult;
import com.nxin.chatbot.usagequota.service.UsageQuotaChecker;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Date;

@Slf4j
@Service
public class ConversationChatChannelServiceImpl implements ConversationChatChannelService {

    @Resource
    private SseEmitterServer sseEmitterServer;
    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private LLMChannelFactory llmChannelFactory;
    @Resource
    private ChatStageDetailService chatStageDetailService;
    @Resource
    private ModelDataService modelDataService;
    @Resource
    private AsyncModelReplyService asyncModelReplyService;
    @Resource
    private SensitiveWordService sensitiveWordService;
    @Resource
    private ReplyTimingIngressSupport replyTimingIngressSupport;
    @Resource
    private WebhookTraceSupport webhookTraceSupport;
    @Resource
    private UsageQuotaChecker usageQuotaChecker;


    /**
     * 1 核心对话接口-chatBot 通道
     *
     * @param webhookVo 会话参数
     * @param userVo    用户信息
     */
    @Override
    public SseEmitter chatChannelWebhookConversation(WebhookVo webhookVo, UserVo userVo) {

//        if (null == webhookVo.getMessages() || (StringUtils.isEmpty(webhookVo.getMessages().getPayload()) && StringUtils.isEmpty(webhookVo.getMessages().getTitle()))) {
//            return SysResult.fail("messages || (title 与 payload 同时为空) 不能为空");
//        }
        if (StringUtils.isEmpty(webhookVo.getBoId()) || StringUtils.isEmpty(webhookVo.getCode()) || null == webhookVo.getType()) {
            log.error("boId || code || type 不能为空");
            return null;
        }
        long time = System.currentTimeMillis();
        //1 参数处理 心联网-164
        //1.1 系统id
        String systemId = null != webhookVo.getSystemId() ? webhookVo.getSystemId() : "1";
        //1.2 产生新的问题id和时间戳
        if (webhookVo.getQuestionId().equals("-1")) {
            String questionId = Constants.PREFIX_OF_QUESTION_ID + UUID.randomUUID().toString().replaceAll("-", "");
            webhookVo.setQuestionId(questionId);
            webhookVo.setCreateTime(String.valueOf(time));
        }
        replyTimingIngressSupport.markRequestIngress(webhookVo);
        //1.3 处理会话id
        boolean tag = false;
        if (StringUtils.isEmpty(webhookVo.getConversationId())) {
            webhookVo.setConversationId(Constants.PREFIX_OF_CONVERSATION_ID + UUID.randomUUID().toString().replaceAll("-", ""));
            tag = true;
        }
        webhookVo.setMessageRound(webhookVo.getConversationId());
        //1.4 处理sender-SSE连接id
        webhookVo.setSender(webhookVo.getQuestionId());
        webhookTraceSupport.applyWebhook(webhookVo);
        //3、建立连接
        SseEmitter sseEmitter = sseEmitterServer.connect(webhookVo);

        UsageQuotaCheckResult quotaCheck = usageQuotaChecker.checkAndConsumeRequest(
            webhookVo.getEnterpriseId(), webhookVo.getGroupId());
        if (quotaCheck != null && quotaCheck.isRejected()) {
            String tip = StringUtils.defaultIfBlank(quotaCheck.getMessage(), "本企业对话额度已用尽");
            replyTimingIngressSupport.recordAbort(webhookVo, "usage-quota");
            if (null != webhookVo.getMessages()) {
                webhookVo.getMessages().setTitle(tip);
                asyncModelReplyService.replyStreamModelWithText(webhookVo);
            }
            return sseEmitter;
        }

        // 4、模型分发-获取模型通道 + 功能--->模型分发 2024-06-28
        webhookVo.setMessageChannel(MessageChannel.CHAT_BOT.getCode());
        LLMChannelAndData channelAndData = llmChannelFactory.createLLMChannel(webhookVo);
        LLMChannel channel = channelAndData.getChannel();
        if (null == channel) {
            String tip = StringUtils.isNotBlank(channelAndData.getText())
                    ? channelAndData.getText()
                    : "抱歉，模型正在努力生成.....请稍后在试！";
            if (null != webhookVo.getMessages()) {
                webhookVo.getMessages().setTitle(tip);
                asyncModelReplyService.replyStreamModelWithText(webhookVo);
            } else {
                replyTimingIngressSupport.recordAbort(webhookVo, "channel-null");
            }
            return sseEmitter;
        }
        //  敏感词检测（数字人 code 参与 severe/default 解析，避免 webhookVo.code 与 accountId 混用）
        DigitalHuman digitalHuman = channelAndData.getDigitalHuman();
        String agentCode = ModerationConfigResolver.resolveDigitalHumanCode(digitalHuman, webhookVo);
        boolean hasSensitive = sensitiveWordService.containsSensitiveWord(webhookVo, agentCode);
        if (hasSensitive) {
            sensitiveWordService.handleSensitiveWord(webhookVo);
        }
        //5 异步处理问题及会话 缓存及入库
        if (tag) {
            //5.1  异步创建会话
            ChatMessageConversation con = ChatMessageConversation.getConversation(webhookVo, systemId, channelAndData.getDigitalHuman(), time, "");
            if (hasSensitive) {
                // 敏感种子不送标题生成模型
                con.getParams().put("skipTitleLlm", true);
            }
            chatMessageService.asyncSaveConversation(con);
        }
        if (hasSensitive) {
            replyTimingIngressSupport.markChannelStart(webhookVo, channelAndData.getBotChannel(),
                    channel.getClass().getSimpleName());
            asyncModelReplyService.replyStreamModelWithText(webhookVo);
            return sseEmitter;
        }
        //5.2 异步创建问题
        ChatMessageHistory question = getQuestion(webhookVo, systemId, channelAndData.getDigitalHuman(), time);
        chatMessageService.asyncSaveChatMessageHistory(question);
        // 保存问题历史
        chatStageDetailService.asyncPushQuestionToQueue(webhookVo, -1);
        // 2、模板回复 ---2025-05-16
        if ("dev".equals(LLMCallback.MODEL_REPLY) && modelDataService.getStreamModelKeyCacheData().containsKey(webhookVo.getMessages().getTitle())) {
            log.info("使用了模板回复 title:【{}】", webhookVo.getMessages().getTitle());
            replyTimingIngressSupport.markChannelStart(webhookVo, channelAndData.getBotChannel(),
                    channel.getClass().getSimpleName());
            asyncModelReplyService.replyStreamModel(webhookVo);
            // 增加问题记录
        } else {
            // 6、请求发出
            replyTimingIngressSupport.markChannelStart(webhookVo, channelAndData.getBotChannel(),
                    channel.getClass().getSimpleName());
            channel.webhookChatChannel(webhookVo, channelAndData.getDigitalHuman(), channelAndData.getBotChannel());
        }
        return sseEmitter;
    }

    private ChatMessageHistory getQuestion(WebhookVo webhookVo, String systemId, DigitalHuman digitalHuman, long time) {
        ChatMessageHistory question = new ChatMessageHistory();
        int position = chatMessageService.getConversationQuestionCount(webhookVo.getConversationId());
        webhookVo.setPosition(position);
        question.setUserId(Long.parseLong(webhookVo.getBoId()));
        question.setHumanCode(webhookVo.getCode());
        question.setRoleType(ResolvedChannelSupport.resolveHistoryRoleType(webhookVo, digitalHuman.getRoleType()));
        question.setQuestionId(webhookVo.getQuestionId());
        question.setConversationId(webhookVo.getConversationId());
        question.setPosition(position);
        question.setSystemId(Integer.parseInt(systemId));
        question.setCreateTime(new Date(time));
        question.setUpdateTime(new Date(time));
        ConversationOrgAttrsSupport.applyFromWebhook(question, webhookVo);
        // 设置params字段（请求参数）
        question.setParams(JSONObject.toJSONString(webhookVo));
        // 初始化新字段
        question.setHasHumanResponse(false);
        question.setIsRead(true);
        question.setMessageCount(1); // 初始只有用户消息
        question.setLastMessageType("user");
        // 组织问答信息
        JSONObject contentItem = new JSONObject();
        //{
        //                    "role": "assistant",
        //                    "id": "c2adafbbe8e14701b2dcfc732d1d8b80_0",
        //                    "contentType": "text",
        //                    "content": "这个错误信息表明你的应用程序在尝试连接到 Eureka 服务注册中心时遇到了问题。具体来说，当应用程序尝试访问 `http://localhost:8761/eureka/` 时，它无法建立连接，因为请求被拒绝了（`Connection refused`）。\n\n`Connection refused` 通常意味着目标服务没有在预期的地址和端口上运行，或者防火墙阻止了连接。以下是一些可能的原因及解决方法：\n\n1. **检查 Eureka 服务器是否正在运行**：\n   - 确保 Eureka Server 应用程序正在运行，并且可以在 `localhost:8761` 上访问。\n   - 尝试通过浏览器或其他工具访问 `http://localhost:8761/` 来确认Eureka Server是否可用。\n\n2. **确认正确的主机名和端口**：\n   - 检查你的配置文件（如 `application.properties` 或 `application.yml`），确保 `eureka.client.serviceUrl.defaultZone` 属性指向了正确的 Eureka 服务地址。\n   - 如果 Eureka 服务运行在不同的主机或容器中，请使用正确的 IP 地址或主机名，而不是 `localhost`。\n\n3. **网络问题**：\n   - 如果 Eureka 服务运行在另一个网络环境中，请检查网络设置，确保客户端可以与服务器通信。\n   - 检查是否有任何防火墙或安全组规则阻止了从客户端到 Eureka 服务器的连接。\n\n4. **依赖项版本冲突**：\n   - 确保所有相关依赖项都是兼容的，并且版本正确。例如，如果使用的是 Spring Cloud 的某个特定版本，确保所有的依赖项都符合该版本的要求。\n\n5. **日志级别调整**：\n   - 调整日志级别以获取更多详细信息，这可能会帮助你诊断问题所在。\n\n如果你已经确认 Eureka 服务正在运行，并且配置正确，但是仍然遇到这个问题，那么可能是由于网络隔离或其他更深层次的问题。在这种情况下，你可能需要进一步调查网络配置或联系系统管理员来协助解决问题。",
        //                    "status": "finished"
        //}
        contentItem.put("userId", webhookVo.getBoId());
        contentItem.put("role", "user");
        contentItem.put("type", "text");
        contentItem.put("content", webhookVo.getMessages().getTitle());
        if (null != webhookVo.getMessages()) {
            if (null != webhookVo.getMessages().getFileUrl()) {
                contentItem.put("fileUrl", webhookVo.getMessages().getFileUrl());
            }
            if (null != webhookVo.getMessages().getFileType()) {
                contentItem.put("fileType", webhookVo.getMessages().getFileType());
            }
        }
        if (null != webhookVo.getMsgInput()) {
            contentItem.putAll(JSONObject.parseObject(webhookVo.getMsgInput()));
        }
        JSONArray content = new JSONArray(1);
        content.add(contentItem);
        question.setContent(content.toJSONString());
        return question;
    }
}
