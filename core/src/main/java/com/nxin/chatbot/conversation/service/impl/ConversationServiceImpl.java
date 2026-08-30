package com.nxin.chatbot.conversation.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.sensitiveWord.support.ModerationConfigResolver;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.enums.MessageChannel;
import com.nxin.chatbot.conversation.enums.MessageChannelType;
import com.nxin.chatbot.conversation.service.AsyncModelReplyService;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.conversation.service.ConversationService;
import com.nxin.chatbot.conversation.support.ConversationOrgAttrsSupport;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.LLMChannelAndData;
import com.nxin.chatbot.llm.LLMChannelFactory;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.service.ChatStageDetailService;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.llm.service.ModelDataService;
import com.nxin.chatbot.llm.service.channel.AbstractChannel;
import com.nxin.chatbot.llm.support.ReplyTimingIngressSupport;
import com.nxin.chatbot.llm.support.ResolvedChannelSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.usagequota.domain.vo.UsageQuotaCheckResult;
import com.nxin.chatbot.usagequota.service.UsageQuotaChecker;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 会话服务 2023-7-13
 *
 * @author slj
 * @date 2023/07/13 17:36
 **/
@Slf4j
@Service
public class ConversationServiceImpl extends AbstractChannel implements ConversationService {

    @Resource
    private LLMChannelFactory llmChannelFactory;
    @Resource
    private ModelDataService modelDataService;
    @Resource
    private AsyncModelReplyService asyncModelReplyService;
    @Resource
    private ChatStageDetailService chatStageDetailService;
    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private SensitiveWordService sensitiveWordService;
    @Resource
    private ReplyTimingIngressSupport replyTimingIngressSupport;
    @Resource
    private UsageQuotaChecker usageQuotaChecker;

    /**
     * 会话
     * <p>
     * 1、处理会话对--模型的分发
     * 2、连接数字人与公众号
     *  参数样例：【WebhookVo(super=Webhook{sender='null', message='null', events=null}, ts=20240831142105793, messages=Messages(title=今日各地生猪价格多数上行。全国23个省份猪价上涨，其余省份稳定。均价最低省份为新疆，外三元生猪均价为9.35元/斤；最高省份为广东，外三元生猪均价为10.18元/斤。 从供给端看：月末养殖端挺价情绪再起，由于前几日猪价持续下滑，部分散户抵触低价出猪，供应缩减。部分区域养户压栏惜售，大猪与标猪价差扩大。今日部分标猪再度被二次育肥截留，多重利好推动猪价上涨。 从需求端看：周末叠加开学，下游屠企采购积极性增加。近几日北方二育入场较积极，屠企主动提价保量，但受白条走货不佳拖累，价格上涨空间有限。 整体来看，月底情绪好转，二育补栏较积极，猪源供应收窄，叠加周末需求有好转预期，屠企采购积极性较好，行情宝预计周末猪价延续涨势。（行情分析仅供参考）https://hqb.nxin.com ←随时查猪价、看资讯, payload=), code=703, type=1, conversationId=null, boId=1673225, enterpriseId=634086739144001641, groupId=957088881000000, factoryId=null, systems=null, messageRound=message-round:$0152835189726031:$703,2158460653299560:$1725085265242, questionId=dbf228112a4e41cebd803af74d2b6ef7, locationInfo=北京市, msgInput={"functionCode":"market_today_pig_news"})】
     *
     * @param webhookVo 参数
     * @return 会话结果
     */
    @Override
    public SysResult<?> webhookConversation(WebhookVo webhookVo) {
        long time = System.currentTimeMillis();
        log.info("【webhook-Conversation】请求参数【{}】", webhookVo.toString());
        webhookVo.setCreateTime(String.valueOf(time));
        //1、参数校验
//        paramsValidation(webhookVo);
        if (null == webhookVo.getMessages() || (StringUtils.isEmpty(webhookVo.getMessages().getPayload()) && StringUtils.isEmpty(webhookVo.getMessages().getTitle()))) {
            return SysResult.fail("messages || (title 与 payload 同时为空) 不能为空");
        }
        if (StringUtils.isEmpty(webhookVo.getBoId()) || StringUtils.isEmpty(webhookVo.getCode()) || null == webhookVo.getType()) {
            return SysResult.fail("boId || code || type 不能为空");
        }
        if (StringUtils.isEmpty(webhookVo.getMessageRound())) {
            return SysResult.fail("messageRound 不能为空");
        }
//        if (StringUtils.isEmpty(webhookVo.getQuestionId())) {
//            return SysResult.fail("questionId 不能为空");
//        }
        //1.2 校验公众号消息类型、chatbot消息类型
        if (MessageChannelType.ACCOUNTS.getId() != webhookVo.getType()
                && MessageChannelType.CHAT_BOT.getId() != webhookVo.getType()) {
            log.error("【webhook-Conversation】不支持的type类型{}", webhookVo.getType());
            return SysResult.fail("不支持的type类型");
        }

        UsageQuotaCheckResult quotaCheck = usageQuotaChecker.checkAndConsumeRequest(
            webhookVo.getEnterpriseId(), webhookVo.getGroupId());
        if (quotaCheck != null && quotaCheck.isRejected()) {
            replyTimingIngressSupport.recordAbort(webhookVo, "usage-quota");
            return SysResult.fail(
                quotaCheck.getCode() != null ? quotaCheck.getCode() : UsageQuotaCheckResult.CODE_QUOTA_EXCEEDED,
                quotaCheck.getMessage());
        }

        String orgId = "0";
        if (StringUtils.isNotEmpty(webhookVo.getEnterpriseId())) {
            orgId = webhookVo.getEnterpriseId();
        }
        else if (StringUtils.isNotEmpty(webhookVo.getGroupId())) {
            orgId = webhookVo.getGroupId();
        }
        String sender = String.format("%S_%s_%s_%s", webhookVo.getBoId(), webhookVo.getCode(), webhookVo.getType(), orgId);
        webhookVo.setSender(sender);
//        webhookVo.setSender(webhookVo.getQuestionId());
        webhookVo.setConversationId(webhookVo.getMessageRound());
        if (StringUtils.isNotBlank(webhookVo.getQuestionId()) && !"-1".equals(webhookVo.getQuestionId())) {
            replyTimingIngressSupport.markRequestIngress(webhookVo);
        }
        //1.1 系统id
        String systemId = null != webhookVo.getSystemId() ? webhookVo.getSystemId() : "1";

        // 3、模型分发-获取模型通道 + 功能--->模型分发 2024-06-28
        webhookVo.setMessageChannel(MessageChannel.ZNT.getCode());
        LLMChannelAndData channelAndData = llmChannelFactory.createLLMChannel(webhookVo);
        log.info("【webhook-Conversation】模型通道【{}】,参数【{}】", channelAndData, webhookVo.getMessages().getTitle());
        if (null == channelAndData || null == channelAndData.getChannel()) {
            String text = null == channelAndData ? "抱歉，模型正在努力生成.....请稍后在试！" : channelAndData.getText();
            replyTimingIngressSupport.recordAbort(webhookVo, "channel-null");
            List<ReplyData> res = handleReplyData(webhookVo, text, CallbackType.REPLY.getCode());
            runStepReplyZnt(webhookVo, "finish", 800, 6, CallbackType.CAPTION.getCode(), "会话开始");
            return SysResult.success(res);
        }
        // 敏感词检测（数字人 code 参与 severe/default 解析）
        String agentCode = ModerationConfigResolver.resolveDigitalHumanCode(channelAndData.getDigitalHuman(), webhookVo);
        boolean hasSensitive = sensitiveWordService.containsSensitiveWord(webhookVo, agentCode);
        if (hasSensitive) {
            sensitiveWordService.handleSensitiveWord(webhookVo);
        }
        //5 异步处理问题及会话 缓存及入库
        //5.1  异步创建会话
        ChatMessageConversation con = ChatMessageConversation.getConversation(webhookVo, systemId, channelAndData.getDigitalHuman(), time, "");
        if (hasSensitive) {
            // 敏感种子不送标题生成模型
            con.getParams().put("skipTitleLlm", true);
        }
        chatMessageService.asyncSaveConversation(con);
        if (hasSensitive) {
            List<ReplyData> replyData = handleReplyData(webhookVo, "", CallbackType.CAPTION.getCode());
            asyncModelReplyService.replyStreamModelWithText(webhookVo);
            return SysResult.success(replyData);
        }
        // 增加问题记录 (注意：这里需要放到createLLMChannel()之后，否则取不到对应数字人的信息)
        chatStageDetailService.asyncPushQuestionToQueue(webhookVo, -1);
        //5.2 异步创建问题
        ChatMessageHistory question = getQuestion(webhookVo, systemId, channelAndData.getDigitalHuman(), time);
        chatMessageService.asyncSaveChatMessageHistory(question);
        // 2、模板回复 ---2025-05-16
        if ("dev".equals(LLMCallback.MODEL_REPLY) && modelDataService.getStreamModelKeyCacheData().containsKey(webhookVo.getMessages().getTitle())) {
            log.info("使用了模板回复 title:【{}】", webhookVo.getMessages().getTitle());
            List<ReplyData> replyData = handleReplyData(webhookVo, "", CallbackType.CAPTION.getCode());
            asyncModelReplyService.replyStreamModel(webhookVo);
            // 增加问题记录
            return SysResult.success(replyData);
        }
        LLMChannel channel = channelAndData.getChannel();
        replyTimingIngressSupport.markChannelStart(webhookVo, channelAndData.getBotChannel(),
                channel.getClass().getSimpleName());
        // 4、请求发出
        return channel.webhook(webhookVo, channelAndData.getDigitalHuman(), channelAndData.getBotChannel());
    }

    private List<ReplyData> handleReplyData(WebhookVo webhookVo, String text, String type) {
        List<ReplyData> res = new ArrayList<>(1);
        ReplyData replyData = new ReplyData(webhookVo.getSender(), text, type, webhookVo.getMessageRound(), webhookVo.getQuestionId());
        replyData.setAppId(webhookVo.getAppId());
        res.add(replyData);
        return res;
    }

    private ChatMessageHistory getQuestion(WebhookVo webhookVo, String systemId, DigitalHuman digitalHuman, long time) {
        ChatMessageHistory question = new ChatMessageHistory();
        int position = chatMessageService.getConversationQuestionCount(webhookVo.getConversationId());
        webhookVo.setPosition(position);
        question.setUserId(Long.parseLong(webhookVo.getBoId()));
        question.setHumanCode(digitalHuman.getCode());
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
//        contentItem.put("id", webhookVo.getQuestionId()+"_0");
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
